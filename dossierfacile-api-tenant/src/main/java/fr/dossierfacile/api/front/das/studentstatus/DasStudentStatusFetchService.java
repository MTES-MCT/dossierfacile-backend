package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.model.das.DasStudentStatementHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * "Statut étudiant à la source": reads the FranceConnect token stored by Keycloak, asks API Particulier for the
 * student status and stores it on the PROFESSIONAL / STUDENT document. The pdf-generator then renders the statement
 * as the first pages of the document PDF.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DasStudentStatusFetchService {

    private final DasStudentStatusEligibility eligibility;
    private final FranceConnectTokenService franceConnectTokenService;
    private final ApiParticulierClient apiParticulierClient;
    private final DasStudentStatusPersistenceService persistenceService;
    private final DasStudentStatusLogService dasStudentStatusLogService;

    public DasStudentStatusFetchModel fetchAndSaveStudentDocument(Tenant tenant, String userJwt) {
        eligibility.check(tenant);
        try {
            FranceConnectAccessToken token = franceConnectTokenService.getFranceConnectAccessToken(userJwt);
            ApiParticulierAnswer response = apiParticulierClient.fetchDasStudentStatus(token.accessToken());
            DasStudentStatementHolder holder = DasStudentStatementHolder.of(response.data(), tenant);
            TenantModel model = persistenceService.save(tenant, response, token, LocalDateTime.now(ZoneId.systemDefault()));
            log.info("Student status stored for tenant {}: {}", tenant.getId(), response.answerSummary());
            return DasStudentStatusFetchModel.of(model, holder, response.data());
        } catch (RuntimeException e) {
            // Not a student, or a student without any admission. These are expected answers, not incidents.
            if (e instanceof StudentUnknownToMesrException || e instanceof NoAdmissionException) {
                log.warn("Student status retrieval failed for tenant {}: {}", tenant.getId(), e.getMessage());
            } else {
                log.error("Student status retrieval failed for tenant {}: {}", tenant.getId(), e.getMessage());
            }
            dasStudentStatusLogService.logFailure(tenant.getId(), e);
            throw e;
        }
    }

    /** The tenant removes the statement; the document stays when it still has files. */
    public TenantModel removeDasStudentStatus(Tenant tenant) {
        return persistenceService.remove(tenant);
    }
}
