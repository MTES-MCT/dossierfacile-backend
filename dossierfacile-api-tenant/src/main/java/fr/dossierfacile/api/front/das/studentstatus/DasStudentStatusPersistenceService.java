package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.amqp.Producer;
import fr.dossierfacile.api.front.mapper.TenantMapper;
import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.api.front.register.enums.StepRegister;
import fr.dossierfacile.api.front.register.form.tenant.DocumentProfessionalForm;
import fr.dossierfacile.api.front.repository.DocumentRepository;
import fr.dossierfacile.api.front.service.interfaces.DocumentService;
import fr.dossierfacile.api.front.service.interfaces.TenantService;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.service.interfaces.LogService;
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
    private final DocumentService documentService;
    private final LogService logService;
    private final TenantCommonRepository tenantRepository;
    private final Producer producer;
    private final DasStudentStatusLogService dasStudentStatusLogService;
    private final TenantMapper tenantMapper;

    /**
     * Saves the PROFESSIONAL document as STUDENT through the regular register step (status reset, document log,
     * dossier PDF reset, document PDF queued), then writes or replaces the {@code das_student_status} row. Files
     * already on the document are kept.
     */
    @Transactional
    public TenantModel save(Tenant tenant, ApiParticulierAnswer response, FranceConnectAccessToken token, LocalDateTime retrievedAt) {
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

    /**
     * Removes the statement, as {@code FileServiceImpl.delete} removes a file. The document goes when nothing is left
     * on it. Otherwise it returns to TO_PROCESS and its PDF is rebuilt from the files alone.
     */
    @Transactional
    public TenantModel remove(Tenant tenant) {
        Document document = documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)
                .orElseThrow(DasStudentStatusNotFoundException::new);
        DasStudentStatus dasStudentStatus = dasStudentStatusRepository.findByDocumentId(document.getId())
                .orElseThrow(DasStudentStatusNotFoundException::new);
        dasStudentStatusRepository.delete(dasStudentStatus);

        tenant.lastUpdateDateProfile(LocalDateTime.now(), DocumentCategory.PROFESSIONAL);
        documentService.markDocumentAsEdited(document);

        if (document.getFiles() == null || document.getFiles().isEmpty()) {
            logService.saveDocumentDeletedLog(document, tenant);
            documentService.delete(document);
        } else {
            tenant.setReadyForAutoValidation(false);
            documentService.changeDocumentStatus(document, DocumentStatus.TO_PROCESS);
            producer.sendDocumentForPdfGeneration(document);
        }
        tenantRepository.save(tenant);
        return tenantMapper.toTenantModel(tenant, null);
    }
}
