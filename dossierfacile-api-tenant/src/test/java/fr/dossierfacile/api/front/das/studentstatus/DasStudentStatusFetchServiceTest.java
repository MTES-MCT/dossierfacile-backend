package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.model.das.DasStudentStatusData;
import fr.dossierfacile.common.model.das.DasStudentStatusData.EnrollmentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DasStudentStatusFetchServiceTest {

    @Mock
    private DasStudentStatusEligibility eligibility;
    @Mock
    private FranceConnectTokenService franceConnectTokenService;
    @Mock
    private ApiParticulierClient apiParticulierClient;
    @Mock
    private DasStudentStatusPersistenceService persistenceService;
    @Mock
    private DasStudentStatusLogService dasStudentStatusLogService;

    @InjectMocks
    private DasStudentStatusFetchService service;

    private Tenant tenant;

    @BeforeEach
    void setUp() {
        tenant = new Tenant();
        tenant.setId(42L);
        tenant.setFirstName("Angela");
        tenant.setLastName("DUBOIS");
        tenant.setFranceConnectBirthDate("1962-08-24");
    }

    @Test
    void fetchesThenStoresAndAnswersTheAdmissionsInDisplayOrder() {
        FranceConnectAccessToken token = new FranceConnectAccessToken("fc", "openid mesri_admissions", null);
        DasStudentStatusData.Admission olderEnrolled = new DasStudentStatusData.Admission("2020-07-01", "2021-08-31", true, "RF1",
                "formation initiale", "33063", "0330023W", "LYCEE");
        DasStudentStatusData.Admission admitted = new DasStudentStatusData.Admission("2026-09-01", "2027-08-31", false, "RF1",
                "formation initiale", "01053", "0011402U", "EGC");
        DasStudentStatusData.Admission unknown = new DasStudentStatusData.Admission("2025-09-01", "2026-08-31", null, null,
                null, null, null, "UNIV");
        DasStudentStatusData.Admission recentEnrolled = new DasStudentStatusData.Admission("2022-09-01", "2023-08-31", true, "RF2",
                "formation continue", "01053", "0010010F", "LYON 1");
        ApiParticulierAnswer response = new ApiParticulierAnswer("url", "siret",
                new DasStudentStatusData(null, List.of(olderEnrolled, admitted, unknown, recentEnrolled)), null, "summary");
        TenantModel expected = TenantModel.builder().id(42L).build();
        when(franceConnectTokenService.getFranceConnectAccessToken("jwt")).thenReturn(token);
        when(apiParticulierClient.fetchDasStudentStatus("fc")).thenReturn(response);
        when(persistenceService.save(eq(tenant), eq(response), eq(token), any(LocalDateTime.class))).thenReturn(expected);

        DasStudentStatusFetchModel result = service.fetchAndSaveStudentDocument(tenant, "jwt");

        assertThat(result.tenant()).isSameAs(expected);
        assertThat(result.holderName()).isEqualTo("Angela DUBOIS");
        // Enrolled first, then admitted, then unknown status; most recent start date first within each group
        assertThat(result.admissions()).extracting(DasStudentStatusFetchModel.AdmissionModel::establishmentName)
                .containsExactly("LYON 1", "LYCEE", "EGC", "UNIV");
        assertThat(result.admissions()).extracting(DasStudentStatusFetchModel.AdmissionModel::status)
                .containsExactly(EnrollmentStatus.ENROLLED, EnrollmentStatus.ENROLLED, EnrollmentStatus.ADMITTED, EnrollmentStatus.UNKNOWN);
        assertThat(result.admissions().get(0).startDate()).isEqualTo("2022-09-01");
        assertThat(result.admissions().get(0).endDate()).isEqualTo("2023-08-31");
        verify(eligibility).check(tenant);
        verify(dasStudentStatusLogService, never()).logFailure(any(), any());
    }

    @Test
    void notEligibleIsForbiddenAndCallsNothing() {
        doThrow(new DasStudentStatusNotEligibleException("flag off")).when(eligibility).check(tenant);

        assertThatThrownBy(() -> service.fetchAndSaveStudentDocument(tenant, "jwt")).isInstanceOf(DasStudentStatusNotEligibleException.class);
        verifyNoInteractions(franceConnectTokenService, apiParticulierClient, persistenceService, dasStudentStatusLogService);
    }

    @Test
    void apiFailureIsLoggedAndRethrownWithoutSavingAnything() {
        when(franceConnectTokenService.getFranceConnectAccessToken("jwt")).thenReturn(new FranceConnectAccessToken("fc", null, null));
        when(apiParticulierClient.fetchDasStudentStatus("fc")).thenThrow(new StudentUnknownToMesrException("25003"));

        assertThatThrownBy(() -> service.fetchAndSaveStudentDocument(tenant, "jwt")).isInstanceOf(StudentUnknownToMesrException.class);

        verify(dasStudentStatusLogService).logFailure(eq(42L), any(StudentUnknownToMesrException.class));
        verifyNoInteractions(persistenceService);
    }

    @Test
    void expiredFranceConnectTokenIsLoggedAndRethrown() {
        when(franceConnectTokenService.getFranceConnectAccessToken(anyString()))
                .thenThrow(new FranceConnectTokenUnavailableException("expired"));

        assertThatThrownBy(() -> service.fetchAndSaveStudentDocument(tenant, "jwt")).isInstanceOf(FranceConnectTokenUnavailableException.class);
        verify(dasStudentStatusLogService).logFailure(eq(42L), any(FranceConnectTokenUnavailableException.class));
        verifyNoInteractions(apiParticulierClient, persistenceService);
    }

    @Test
    void databaseFailureIsLoggedToo() {
        ApiParticulierAnswer response = new ApiParticulierAnswer("url", "siret", new DasStudentStatusData(null, List.of(
                new DasStudentStatusData.Admission("2025-09-01", null, true, null, null, null, null, "UNIV"))), null, "summary");
        when(franceConnectTokenService.getFranceConnectAccessToken("jwt")).thenReturn(new FranceConnectAccessToken("fc", null, null));
        when(apiParticulierClient.fetchDasStudentStatus("fc")).thenReturn(response);
        when(persistenceService.save(any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.fetchAndSaveStudentDocument(tenant, "jwt")).isInstanceOf(IllegalStateException.class);
        verify(dasStudentStatusLogService).logFailure(eq(42L), any(IllegalStateException.class));
    }
}
