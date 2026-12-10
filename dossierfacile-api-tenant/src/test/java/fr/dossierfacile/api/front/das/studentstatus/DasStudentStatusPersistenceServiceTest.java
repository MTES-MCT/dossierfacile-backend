package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import fr.dossierfacile.api.front.amqp.Producer;
import fr.dossierfacile.api.front.mapper.TenantMapper;
import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.api.front.register.enums.StepRegister;
import fr.dossierfacile.api.front.register.form.tenant.DocumentProfessionalForm;
import fr.dossierfacile.api.front.repository.DocumentRepository;
import fr.dossierfacile.api.front.service.interfaces.DocumentService;
import fr.dossierfacile.api.front.service.interfaces.TenantService;
import fr.dossierfacile.common.entity.Document;
import fr.dossierfacile.common.entity.File;
import fr.dossierfacile.common.entity.DasStudentStatus;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.DocumentCategory;
import fr.dossierfacile.common.enums.DocumentStatus;
import fr.dossierfacile.common.enums.DocumentSubCategory;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.service.interfaces.LogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DasStudentStatusPersistenceServiceTest {

    @Mock
    private TenantService tenantService;
    @Mock
    private DocumentRepository documentRepository;
    @Mock
    private DasStudentStatusRepository dasStudentStatusRepository;
    @Mock
    private DocumentService documentService;
    @Mock
    private LogService logService;
    @Mock
    private TenantCommonRepository tenantRepository;
    @Mock
    private Producer producer;
    @Mock
    private DasStudentStatusLogService dasStudentStatusLogService;
    @Mock
    private TenantMapper tenantMapper;

    @InjectMocks
    private DasStudentStatusPersistenceService service;

    private final FranceConnectAccessToken token = new FranceConnectAccessToken("fc", "openid mesri_admissions", null);
    private final ApiParticulierAnswer response = new ApiParticulierAnswer("https://api/v3/mesri", "12006701200027",
            new DasStudentStatusData(null, List.of(
                    new DasStudentStatusData.Admission("2025-09-01", "2026-08-31", true, "RF1", "formation initiale", "75056", "0751717J", "UNIV"),
                    new DasStudentStatusData.Admission("2024-09-01", "2025-08-31", false, null, null, null, null, "LYCEE"))),
            JsonNodeFactory.instance.objectNode().put("champ_inconnu", "x"), "summary");
    private final LocalDateTime retrievedAt = LocalDateTime.of(2026, 12, 9, 10, 30);
    private final TenantModel mapped = TenantModel.builder().id(42L).build();

    private Tenant tenant;
    private Document document;

    @BeforeEach
    void setUp() {
        tenant = Tenant.builder().id(42L).documents(new ArrayList<>()).build();
        document = Document.builder().id(7L).tenant(tenant).documentCategory(DocumentCategory.PROFESSIONAL)
                .documentSubCategory(DocumentSubCategory.STUDENT).files(new ArrayList<>()).build();
        lenient().when(tenantMapper.toTenantModel(tenant, null)).thenReturn(mapped);
    }

    // The register step, mocked here, queues the document PDF
    @Test
    void saveOnANewDocumentCreatesTheRowWithoutQueuingThePdfAgain() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant))
                .thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.empty());

        TenantModel result = service.save(tenant, response, token, retrievedAt);

        assertThat(result).isSameAs(mapped);
        ArgumentCaptor<DocumentProfessionalForm> form = ArgumentCaptor.forClass(DocumentProfessionalForm.class);
        verify(tenantService).saveStepRegister(eq(tenant), form.capture(), eq(StepRegister.DOCUMENT_PROFESSIONAL));
        assertThat(form.getValue().getTypeDocumentProfessional()).isEqualTo(DocumentSubCategory.STUDENT);
        assertThat(form.getValue().getDocuments()).isEmpty();

        ArgumentCaptor<DasStudentStatus> saved = ArgumentCaptor.forClass(DasStudentStatus.class);
        verify(dasStudentStatusRepository).save(saved.capture());
        assertThat(saved.getValue().getDocument()).isSameAs(document);
        assertThat(saved.getValue().getRetrievedAt()).isEqualTo(retrievedAt);
        assertThat(saved.getValue().getFcScope()).isEqualTo("openid mesri_admissions");
        assertThat(saved.getValue().getSourceUrl()).isEqualTo("https://api/v3/mesri");
        assertThat(saved.getValue().getRecipientSiret()).isEqualTo("12006701200027");
        assertThat(saved.getValue().getAdmissionCount()).isEqualTo(2);
        assertThat(saved.getValue().getData()).isSameAs(response.data());
        assertThat(saved.getValue().getRawResponse()).isSameAs(response.rawResponse());
        verify(producer, never()).sendDocumentForPdfGeneration(any());
        verify(dasStudentStatusLogService).logSuccess(42L, response.data(), token);
    }

    @Test
    void saveOnAnExistingDocumentReplacesTheRowWithoutQueuingThePdfAgain() {
        DasStudentStatus existing = DasStudentStatus.builder().id(3L).document(document).retrievedAt(retrievedAt.minusDays(30)).build();
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.of(existing));

        service.save(tenant, response, token, retrievedAt);

        verify(dasStudentStatusRepository).save(existing);
        assertThat(existing.getRetrievedAt()).isEqualTo(retrievedAt);
        assertThat(existing.getData()).isSameAs(response.data());
        assertThat(existing.getRawResponse()).isSameAs(response.rawResponse());
        verify(producer, never()).sendDocumentForPdfGeneration(any());
    }

    @Test
    void removeDeletesTheDocumentWhenNoFileIsLeft() {
        DasStudentStatus existing = DasStudentStatus.builder().id(3L).document(document).build();
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.of(existing));

        TenantModel result = service.remove(tenant);

        assertThat(result).isSameAs(mapped);
        verify(dasStudentStatusRepository).delete(existing);
        verify(documentService).markDocumentAsEdited(document);
        verify(logService).saveDocumentDeletedLog(document, tenant);
        verify(documentService).delete(document);
        verify(producer, never()).sendDocumentForPdfGeneration(any());
        assertThat(tenant.getLastUpdateDate()).isNotNull();
    }

    @Test
    void removeKeepsTheDocumentAndRebuildsItsPdfWhenFilesRemain() {
        document.getFiles().add(File.builder().id(1L).document(document).build());
        DasStudentStatus existing = DasStudentStatus.builder().id(3L).document(document).build();
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.of(existing));

        service.remove(tenant);

        verify(dasStudentStatusRepository).delete(existing);
        verify(documentService, never()).delete(any(Document.class));
        verify(documentService).changeDocumentStatus(document, DocumentStatus.TO_PROCESS);
        verify(producer).sendDocumentForPdfGeneration(document);
        assertThat(tenant.getReadyForAutoValidation()).isFalse();
    }

    @Test
    void removeWithoutStatementIsNotFound() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.remove(tenant)).isInstanceOf(DasStudentStatusNotFoundException.class);
        verify(documentService, never()).delete(any(Document.class));
    }
}
