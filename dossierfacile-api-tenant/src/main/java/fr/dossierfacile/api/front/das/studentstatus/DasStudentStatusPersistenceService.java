package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.mapper.TenantMapper;
import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.api.front.register.enums.StepRegister;
import fr.dossierfacile.api.front.register.form.tenant.DocumentProfessionalForm;
import fr.dossierfacile.api.front.repository.DocumentRepository;
import fr.dossierfacile.api.front.service.interfaces.TenantService;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Database side of the student status. Its transactions start once the external calls are over.
 */
@Service
@RequiredArgsConstructor
public class DasStudentStatusPersistenceService {

    private final TenantService tenantService;
    private final DocumentRepository documentRepository;
    private final DasStudentStatusRepository dasStudentStatusRepository;
    private final TenantCommonRepository tenantRepository;
    private final DasStudentStatusRemoval dasStudentStatusRemoval;
    private final DasStudentStatusLogService dasStudentStatusLogService;
    private final TenantMapper tenantMapper;
    private final DasStudentStatusEligibility eligibility;
    private final EntityManager entityManager;

    /**
     * Saves the PROFESSIONAL document as STUDENT through the regular register step (status reset, document log,
     * dossier PDF reset, document PDF queued), then writes or replaces the {@code das_student_status} row. Files
     * already on the document are kept.
     */
    @Transactional
    public TenantModel save(Tenant loadedTenant, ApiParticulierAnswer response, FranceConnectAccessToken token, LocalDateTime retrievedAt) {
        Tenant tenant = lockAndReload(loadedTenant);
        eligibility.check(tenant);

        DocumentProfessionalForm form = new DocumentProfessionalForm();
        form.setTypeDocumentProfessional(DocumentSubCategory.STUDENT);
        tenantService.saveStepRegister(tenant, form, StepRegister.DOCUMENT_PROFESSIONAL);

        Document document = documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)
                .orElseThrow(() -> new IllegalStateException("PROFESSIONAL document missing after the register step for tenant " + tenant.getId()));
        DasStudentStatus dasStudentStatus = dasStudentStatusRepository.findByDocumentId(document.getId())
                .orElseGet(() -> DasStudentStatus.builder().document(document).build());
        dasStudentStatus.setRetrievedAt(retrievedAt);
        dasStudentStatus.setFcScope(token.scope());
        dasStudentStatus.setSourceUrl(response.sourceUrl());
        dasStudentStatus.setRecipientSiret(response.recipientSiret());
        dasStudentStatus.setAdmissionCount(response.data().admissions().size());
        dasStudentStatus.setData(response.data());
        dasStudentStatus.setRawResponse(response.rawResponse());
        dasStudentStatusRepository.save(dasStudentStatus);

        dasStudentStatusLogService.logSuccess(tenant.getId(), response.data(), token);
        // Mapped after the row exists, so the answer carries DocumentModel.dasStudentStatus
        return tenantMapper.toTenantModel(tenant, null);
    }

    // Open-in-view keeps the tenant of the request in the persistence context: a query would return it unchanged,
    // so refresh() is what reads the row again
    private Tenant lockAndReload(Tenant tenant) {
        if (!entityManager.contains(tenant)) {
            return entityManager.find(Tenant.class, tenant.getId(), LockModeType.PESSIMISTIC_WRITE);
        }
        entityManager.refresh(tenant, LockModeType.PESSIMISTIC_WRITE);
        return tenant;
    }

    /** Removes the statement on the tenant's request, see {@link DasStudentStatusRemoval#remove}. */
    @Transactional
    public TenantModel remove(Tenant tenant) {
        Document document = documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)
                .orElseThrow(DasStudentStatusNotFoundException::new);
        DasStudentStatus dasStudentStatus = dasStudentStatusRepository.findByDocumentId(document.getId())
                .orElseThrow(DasStudentStatusNotFoundException::new);
        dasStudentStatusRemoval.remove(tenant, dasStudentStatus);
        tenantRepository.save(tenant);
        return tenantMapper.toTenantModel(tenant, null);
    }
}
