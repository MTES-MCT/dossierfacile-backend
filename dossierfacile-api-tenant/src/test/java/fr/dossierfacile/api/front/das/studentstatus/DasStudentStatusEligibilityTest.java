package fr.dossierfacile.api.front.das.studentstatus;

import fr.dossierfacile.common.entity.ApartmentSharing;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.ApplicationType;
import fr.dossierfacile.common.enums.TenantOwnerType;
import fr.dossierfacile.common.service.interfaces.FeatureFlagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

class DasStudentStatusEligibilityTest {

    private FeatureFlagService featureFlagService;
    private DasStudentStatusEligibility eligibility;
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        featureFlagService = mock(FeatureFlagService.class);
        eligibility = new DasStudentStatusEligibility("https://staging.particulier.api.gouv.fr", featureFlagService);
        tenant = new Tenant();
        tenant.setId(42L);
        tenant.setFranceConnect(true);
        tenant.setApartmentSharing(ApartmentSharing.builder().applicationType(ApplicationType.ALONE).build());
    }

    @Test
    void eligibleWhenAllRulesPass() {
        when(featureFlagService.isFeatureEnabledForUser(42L, DasStudentStatusEligibility.FEATURE_FLAG_KEY)).thenReturn(true);

        assertThat(eligibility.isEligible(tenant)).isTrue();
        eligibility.check(tenant);
    }

    @Test
    void notEligibleWhenFlagIsOff() {
        when(featureFlagService.isFeatureEnabledForUser(42L, DasStudentStatusEligibility.FEATURE_FLAG_KEY)).thenReturn(false);

        assertThat(eligibility.isEligible(tenant)).isFalse();
        assertThatThrownBy(() -> eligibility.check(tenant)).isInstanceOf(DasStudentStatusNotEligibleException.class)
                .hasMessageContaining("das-student-status");
    }

    @Test
    void notEligibleWhenNotFranceConnectedAndFlagIsNotEvenChecked() {
        tenant.setFranceConnect(false);

        assertThat(eligibility.isEligible(tenant)).isFalse();
        verify(featureFlagService, never()).isFeatureEnabledForUser(anyLong(), any(String.class));
    }

    // The FranceConnect identity belongs to the account holder, not to the third party they fill the file for
    @Test
    void notEligibleWhenTheFileIsForAThirdParty() {
        tenant.setOwnerType(TenantOwnerType.THIRD_PARTY);

        assertThatThrownBy(() -> eligibility.check(tenant)).isInstanceOf(DasStudentStatusNotEligibleException.class)
                .hasMessageContaining("third party");
        verify(featureFlagService, never()).isFeatureEnabledForUser(anyLong(), any(String.class));
    }

    @Test
    void eligibleWhenTheAccountHolderIsTheTenant() {
        tenant.setOwnerType(TenantOwnerType.SELF);
        when(featureFlagService.isFeatureEnabledForUser(42L, DasStudentStatusEligibility.FEATURE_FLAG_KEY)).thenReturn(true);

        assertThat(eligibility.isEligible(tenant)).isTrue();
    }

    @Test
    void notEligibleForCoupleApplications() {
        tenant.getApartmentSharing().setApplicationType(ApplicationType.COUPLE);

        assertThatThrownBy(() -> eligibility.check(tenant)).isInstanceOf(DasStudentStatusNotEligibleException.class)
                .hasMessageContaining("ALONE");
    }

    @Test
    void notEligibleWhenApiParticulierIsNotConfigured() {
        DasStudentStatusEligibility unconfigured = new DasStudentStatusEligibility("", featureFlagService);

        assertThat(unconfigured.isEligible(tenant)).isFalse();
        verify(featureFlagService, never()).isFeatureEnabledForUser(anyLong(), any(String.class));
    }
}
