package fr.dossierfacile.api.front.das.studentstatus;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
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
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.repository.DasStudentStatusRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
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
    private TenantCommonRepository tenantRepository;
    @Mock
    private DasStudentStatusRemoval dasStudentStatusRemoval;
    @Mock
    private DasStudentStatusLogService dasStudentStatusLogService;
    @Mock
    private TenantMapper tenantMapper;
    @Mock
    private DasStudentStatusEligibility eligibility;
    @Mock
    private EntityManager entityManager;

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
        // Open-in-view: the tenant of the request is still managed when the save starts
        lenient().when(entityManager.contains(tenant)).thenReturn(true);
    }

    @Test
    void saveReadsTheTenantAgainUnderALockBeforeWriting() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));

        service.save(tenant, response, token, retrievedAt);

        var order = inOrder(entityManager, eligibility, tenantService);
        order.verify(entityManager).refresh(tenant, LockModeType.PESSIMISTIC_WRITE);
        order.verify(eligibility).check(tenant);
        order.verify(tenantService).saveStepRegister(eq(tenant), any(), eq(StepRegister.DOCUMENT_PROFESSIONAL));
    }

    @Test
    void saveLoadsADetachedTenantUnderALock() {
        Tenant detached = Tenant.builder().id(42L).build();
        when(entityManager.contains(detached)).thenReturn(false);
        when(entityManager.find(Tenant.class, 42L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(tenant);
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));

        TenantModel result = service.save(detached, response, token, retrievedAt);

        assertThat(result).isSameAs(mapped);
        verify(tenantService).saveStepRegister(eq(tenant), any(), eq(StepRegister.DOCUMENT_PROFESSIONAL));
    }

    @Test
    void saveStopsWhenTheTenantLeftTheScopeDuringTheExternalCalls() {
        doThrow(new DasStudentStatusNotEligibleException("third party")).when(eligibility).check(tenant);

        assertThatThrownBy(() -> service.save(tenant, response, token, retrievedAt))
                .isInstanceOf(DasStudentStatusNotEligibleException.class);
        verify(tenantService, never()).saveStepRegister(any(), any(), any());
        verify(dasStudentStatusRepository, never()).save(any());
    }

    @Test
    void saveOnANewDocumentCreatesTheRow() {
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
        verify(dasStudentStatusLogService).logSuccess(42L, response.data(), token);
    }

    @Test
    void saveOnAnExistingDocumentReplacesTheRow() {
        DasStudentStatus existing = DasStudentStatus.builder().id(3L).document(document).retrievedAt(retrievedAt.minusDays(30)).build();
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.of(existing));

        service.save(tenant, response, token, retrievedAt);

        verify(dasStudentStatusRepository).save(existing);
        assertThat(existing.getRetrievedAt()).isEqualTo(retrievedAt);
        assertThat(existing.getData()).isSameAs(response.data());
        assertThat(existing.getRawResponse()).isSameAs(response.rawResponse());
    }

    @Test
    void removeDelegatesToTheRemovalAndSavesTheTenant() {
        DasStudentStatus existing = DasStudentStatus.builder().id(3L).document(document).build();
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.of(existing));

        TenantModel result = service.remove(tenant);

        assertThat(result).isSameAs(mapped);
        var order = inOrder(dasStudentStatusRemoval, tenantRepository);
        order.verify(dasStudentStatusRemoval).remove(tenant, existing);
        order.verify(tenantRepository).save(tenant);
    }

    @Test
    void removeWithoutStatementIsNotFound() {
        when(documentRepository.findFirstByDocumentCategoryAndTenant(DocumentCategory.PROFESSIONAL, tenant)).thenReturn(Optional.of(document));
        when(dasStudentStatusRepository.findByDocumentId(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.remove(tenant)).isInstanceOf(DasStudentStatusNotFoundException.class);
        verify(dasStudentStatusRemoval, never()).remove(any(), any());
    }
}
