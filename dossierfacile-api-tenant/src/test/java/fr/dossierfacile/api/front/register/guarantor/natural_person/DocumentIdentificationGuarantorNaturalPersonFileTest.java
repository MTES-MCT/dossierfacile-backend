package fr.dossierfacile.api.front.register.guarantor.natural_person;

import fr.dossierfacile.api.front.register.form.guarantor.natural_person.DocumentIdentificationGuarantorNaturalPersonFileForm;
import fr.dossierfacile.api.front.repository.DocumentRepository;
import fr.dossierfacile.api.front.repository.GuarantorRepository;
import fr.dossierfacile.api.front.service.interfaces.ApartmentSharingService;
import fr.dossierfacile.api.front.service.interfaces.DocumentService;
import fr.dossierfacile.api.front.service.interfaces.TenantStatusService;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.Guarantor;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.enums.TypeGuarantor;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.service.FileUploadPreprocessor;
import fr.dossierfacile.document.analysis.service.DocumentIAService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentIdentificationGuarantorNaturalPersonFileTest {

    @Mock
    private TenantCommonRepository tenantRepository;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private GuarantorRepository guarantorRepository;
    @Mock
    private DocumentService documentService;
    @Mock
    private TenantStatusService tenantStatusService;
    @Mock
    private ApartmentSharingService apartmentSharingService;
    @Mock
    private DocumentIAService documentIAService;
    @Mock
    private FileUploadPreprocessor fileUploadPreprocessor;

    @InjectMocks
    private DocumentIdentificationGuarantorNaturalPersonFile step;

    private final Tenant tenant = Tenant.builder().id(1L).build();
    private final Guarantor guarantor = Guarantor.builder().id(2L).typeGuarantor(TypeGuarantor.NATURAL_PERSON).build();
    private final Document document = Document.builder()
            .id(1L)
            .guarantor(guarantor)
            .documentSubCategory(DocumentSubCategory.FRENCH_IDENTITY_CARD)
            .build();

    @BeforeEach
    void setUp() {
        // Mockito injects the constructor arguments only, not the field of the parent class
        ReflectionTestUtils.setField(step, "fileUploadPreprocessor", fileUploadPreprocessor);
        when(guarantorRepository.findByTenantAndTypeGuarantorAndId(tenant, TypeGuarantor.NATURAL_PERSON, 2L))
                .thenReturn(Optional.of(guarantor));
        when(documentRepository.findFirstByDocumentCategoryAndGuarantor(DocumentCategory.IDENTIFICATION, guarantor))
                .thenReturn(Optional.of(document));
    }

    @Test
    void should_detach_analysis_report_when_document_type_changes() {
        step.saveDocument(tenant, form(DocumentSubCategory.FRENCH_PASSPORT));

        verify(documentIAService).detachAnalysisReport(document);
    }

    @Test
    void should_keep_analysis_report_when_document_type_does_not_change() {
        step.saveDocument(tenant, form(DocumentSubCategory.FRENCH_IDENTITY_CARD));

        verify(documentIAService, never()).detachAnalysisReport(any());
    }

    private static DocumentIdentificationGuarantorNaturalPersonFileForm form(DocumentSubCategory subCategory) {
        var form = new DocumentIdentificationGuarantorNaturalPersonFileForm();
        form.setGuarantorId(2L);
        form.setTypeDocumentIdentification(subCategory);
        return form;
    }
}
