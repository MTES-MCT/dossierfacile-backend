package fr.gouv.bo.service;

import fr.dossierfacile.common.entity.ApartmentSharing;
import fr.dossierfacile.common.entity.BOUser;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.enums.TenantFileStatus;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.SharedFileRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.service.interfaces.OperatorReviewPolicy;
import fr.gouv.bo.repository.DocumentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenantServiceDeleteFileTest {

    @Mock
    private SharedFileRepository sharedFileRepository;
    @Mock
    private TenantLogService tenantLogService;
    @Mock
    private DocumentService documentService;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private ApartmentSharingService apartmentSharingService;
    @Mock
    private TenantCommonRepository tenantRepository;
    @Mock
    private OperatorReviewPolicy operatorReviewPolicy;
    @Mock
    private DasStudentStatusRepository dasStudentStatusRepository;

    @InjectMocks
    private TenantService tenantService;

    private final BOUser operator = BOUser.builder().id(20L).build();
    private Tenant tenant;
    private Document document;
    private File file;

    @BeforeEach
    void setUp() {
        tenant = Tenant.builder().id(1L).status(TenantFileStatus.TO_PROCESS).apartmentSharing(new ApartmentSharing())
                .documents(new ArrayList<>()).guarantors(new ArrayList<>()).build();
        document = Document.builder().id(7L).tenant(tenant).documentCategory(DocumentCategory.PROFESSIONAL)
                .documentSubCategory(DocumentSubCategory.STUDENT).documentStatus(DocumentStatus.VALIDATED)
                .files(new ArrayList<>()).build();
        tenant.getDocuments().add(document);
        file = File.builder().id(3L).document(document).build();
        document.getFiles().add(file);
        when(sharedFileRepository.findById(3L)).thenReturn(Optional.of(file));
        // The tenant status does not change, so updateTenantStatus stops after saving it
        when(operatorReviewPolicy.resolveStatus(any(), any())).thenReturn(TenantFileStatus.TO_PROCESS);
    }

    @Test
    void keepsTheDocumentWithTheStudentStatementWhenItsLastFileIsRemoved() {
        when(dasStudentStatusRepository.existsByDocumentId(7L)).thenReturn(true);

        tenantService.deleteFile(3L, operator);

        verify(sharedFileRepository).delete(file);
        verify(documentService, never()).deleteDocument(anyLong());
        verify(tenantLogService, never()).addDeleteDocumentLog(any(), any(), any());
        assertThat(document.getDocumentStatus()).isEqualTo(DocumentStatus.TO_PROCESS);
        verify(documentRepository).save(document);
        verify(documentService).regeneratePdf(document);
        assertThat(tenant.getDocuments()).containsExactly(document);
    }

    @Test
    void deletesTheDocumentWithoutStatementWhenItsLastFileIsRemoved() {
        when(dasStudentStatusRepository.existsByDocumentId(7L)).thenReturn(false);

        tenantService.deleteFile(3L, operator);

        verify(documentService).deleteDocument(7L);
        verify(tenantLogService).addDeleteDocumentLog(1L, 20L, document);
        verify(documentService, never()).regeneratePdf(any());
        assertThat(tenant.getDocuments()).isEmpty();
    }

    @Test
    void keepsTheDocumentWithoutQueryingTheStatementWhenFilesRemain() {
        document.getFiles().add(File.builder().id(4L).document(document).build());

        tenantService.deleteFile(3L, operator);

        verify(documentService, never()).deleteDocument(anyLong());
        verify(documentService).regeneratePdf(document);
        verify(dasStudentStatusRepository, never()).existsByDocumentId(any());
        assertThat(document.getFiles()).hasSize(1);
    }
}
