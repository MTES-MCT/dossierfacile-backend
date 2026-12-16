package fr.dossierfacile.api.front.register.tenant;

import fr.dossierfacile.api.front.register.DocumentSaveResult;
import fr.dossierfacile.api.front.register.form.tenant.DocumentProfessionalForm;
import fr.dossierfacile.api.front.repository.DocumentRepository;
import fr.dossierfacile.api.front.service.interfaces.ApartmentSharingService;
import fr.dossierfacile.api.front.service.interfaces.DocumentService;
import fr.dossierfacile.api.front.service.interfaces.TenantStatusService;
import fr.dossierfacile.common.entity.ApartmentSharing;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.ApplicationType;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.service.FileUploadPreprocessor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentProfessionalTest {

    @Mock
    private TenantCommonRepository tenantRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DocumentService documentService;
    @Mock
    private TenantStatusService tenantStatusService;
    @Mock
    private ApartmentSharingService apartmentSharingService;
    @Mock
    private DasStudentStatusRepository dasStudentStatusRepository;
    @Mock
    private FileUploadPreprocessor fileUploadPreprocessor;

    @InjectMocks
    private DocumentProfessional documentProfessional;

    private Tenant tenant;
    private Document existing;

    @BeforeEach
    void setUp() throws Exception {
        // Field of the abstract step, not reached by constructor injection
        ReflectionTestUtils.setField(documentProfessional, "fileUploadPreprocessor", fileUploadPreprocessor);
        when(fileUploadPreprocessor.prepareValidatedFiles(any())).thenReturn(List.of());
        ApartmentSharing apartmentSharing = ApartmentSharing.builder().id(1L).applicationType(ApplicationType.ALONE).build();
        tenant = Tenant.builder().id(1L).apartmentSharing(apartmentSharing).documents(new ArrayList<>()).build();
        apartmentSharing.setTenants(List.of(tenant));
        existing = Document.builder().id(7L).tenant(tenant).documentCategory(DocumentCategory.PROFESSIONAL)
                .documentSubCategory(DocumentSubCategory.STUDENT).documentStatus(DocumentStatus.VALIDATED).build();
        when(documentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private static DocumentProfessionalForm form(DocumentSubCategory subCategory) {
        DocumentProfessionalForm form = new DocumentProfessionalForm();
        form.setTypeDocumentProfessional(subCategory);
        return form;
    }

    // The tenant now declares another situation, so the MESR statement no longer describes the document
    @Test
    void changingTheSubCategoryDropsTheDasStudentStatus() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(existing));

        DocumentSaveResult result = documentProfessional.saveDocument(tenant, form(DocumentSubCategory.CDI));

        verify(dasStudentStatusRepository).deleteByDocumentId(7L);
        assertThat(result.created()).isFalse();
        assertThat(result.document().getDocumentSubCategory()).isEqualTo(DocumentSubCategory.CDI);
        assertThat(result.document().getDocumentStatus()).isEqualTo(DocumentStatus.TO_PROCESS);
    }

    @Test
    void keepingTheStudentSubCategoryKeepsTheDasStudentStatus() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(existing));

        documentProfessional.saveDocument(tenant, form(DocumentSubCategory.STUDENT));

        verify(dasStudentStatusRepository, never()).deleteByDocumentId(any());
    }

    @Test
    void aNewDocumentHasNothingToDrop() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.empty());

        DocumentSaveResult result = documentProfessional.saveDocument(tenant, form(DocumentSubCategory.STUDENT));

        verify(dasStudentStatusRepository, never()).deleteByDocumentId(any());
        assertThat(result.created()).isTrue();
    }
}
