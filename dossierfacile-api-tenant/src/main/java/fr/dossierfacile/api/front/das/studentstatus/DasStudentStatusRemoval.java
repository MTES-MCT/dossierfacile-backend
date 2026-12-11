package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.amqp.Producer;
import fr.dossierfacile.api.front.service.interfaces.DocumentService;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.service.interfaces.LogService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Removes the MESR statement from its document. It is not part of {@link DasStudentStatusPersistenceService}, which
 * depends on the register steps through {@code TenantService}, so that the register steps can call it.
 */
@Component
@RequiredArgsConstructor
public class DasStudentStatusRemoval {

    private final DasStudentStatusRepository dasStudentStatusRepository;
    private final DocumentService documentService;
    private final LogService logService;
    private final Producer producer;

    /**
     * Removes the statement of a tenant who leaves the scope, by switching to a third party file or to a couple or
     * group application. The statement holds the account holder's status and is only valid in an ALONE file the
     * account holder fills for themselves. Does nothing without a statement.
     */
    public void removeIfPresent(Tenant tenant) {
        CollectionUtils.emptyIfNull(tenant.getDocuments()).stream()
                .filter(document -> document.getDocumentCategory() == DocumentCategory.PROFESSIONAL
                        && document.getDocumentSubCategory() == DocumentSubCategory.STUDENT
                        && document.getId() != null)
                .findFirst()
                .flatMap(document -> dasStudentStatusRepository.findByDocumentId(document.getId()))
                .ifPresent(dasStudentStatus -> remove(tenant, dasStudentStatus));
    }

    /**
     * Removes the statement, as {@code FileServiceImpl.delete} removes a file. The document goes when nothing is left
     * on it. Otherwise it returns to TO_PROCESS and its PDF is rebuilt from the files alone. The caller saves the tenant.
     */
    public void remove(Tenant tenant, DasStudentStatus dasStudentStatus) {
        Document document = dasStudentStatus.getDocument();
        dasStudentStatusRepository.delete(dasStudentStatus);

        tenant.lastUpdateDateProfile(LocalDateTime.now(ZoneId.systemDefault()), DocumentCategory.PROFESSIONAL);
        documentService.markDocumentAsEdited(document);

        if (CollectionUtils.isEmpty(document.getFiles())) {
            logService.saveDocumentDeletedLog(document, tenant);
            documentService.delete(document);
        } else {
            tenant.setReadyForAutoValidation(false);
            documentService.changeDocumentStatus(document, DocumentStatus.TO_PROCESS);
            producer.sendDocumentForPdfGeneration(document);
        }
    }
}
