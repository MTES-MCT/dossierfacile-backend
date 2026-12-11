package fr.dossierfacile.api.front.register.tenant;

import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusRemoval;
import fr.dossierfacile.api.front.mapper.TenantMapper;
import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.api.front.register.form.tenant.ApplicationFormV2;
import fr.dossierfacile.api.front.register.form.tenant.CoTenantForm;
import fr.dossierfacile.api.front.security.interfaces.ClientAuthenticationFacade;
import fr.dossierfacile.api.front.service.interfaces.ApartmentSharingService;
import fr.dossierfacile.api.front.service.interfaces.KeycloakService;
import fr.dossierfacile.api.front.service.interfaces.MailService;
import fr.dossierfacile.api.front.service.interfaces.PasswordRecoveryTokenService;
import fr.dossierfacile.api.front.service.interfaces.TenantStatusService;
import fr.dossierfacile.api.front.service.interfaces.UserRoleService;
import fr.dossierfacile.api.front.service.interfaces.UserService;
import fr.dossierfacile.common.entity.ApartmentSharing;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.enums.ApplicationType;
import fr.dossierfacile.common.repository.ApartmentSharingRepository;
import fr.dossierfacile.common.repository.TenantCommonRepository;
import fr.dossierfacile.common.service.interfaces.LogService;
import fr.dossierfacile.common.service.interfaces.LotteryTicketService;
import fr.dossierfacile.common.service.interfaces.PartnerCallBackService;
import org.apache.commons.lang3.tuple.ImmutablePair;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class ApplicationTest {

    @Mock
    ApartmentSharingService apartmentSharingService;
    @Mock
    PartnerCallBackService partnerCallBackService;
    @Mock
    KeycloakService keycloakService;
    @Mock
    TenantCommonRepository tenantCommonRepository;
    @Mock
    ApartmentSharingRepository apartmentSharingRepository;
    @Mock
    UserService userService;
    @Mock
    UserRoleService userRoleService;
    @Mock
    PasswordRecoveryTokenService passwordRecoveryTokenService;
    @Mock
    MailService mailService;
    @Mock
    LogService logService;
    @Mock
    TenantMapper tenantMapper;
    @Mock
    ClientAuthenticationFacade clientAuthenticationFacade;
    @Mock
    TenantStatusService tenantStatusService;
    @Mock
    LotteryTicketService lotteryTicketService;
    @Mock
    DasStudentStatusRemoval dasStudentStatusRemoval;

    @Spy
    @InjectMocks
    private Application application;

    @Test
    void process_whenTenantIsSame() {
        Tenant dbCoTenant = Tenant.builder().id(2L).firstName("first").lastName("last").build();
        Tenant dbMainTenant = Tenant.builder().apartmentSharing(
                ApartmentSharing.builder().tenants(Collections.singletonList(dbCoTenant)).build()
        ).build();

        ApplicationFormV2 form = ApplicationFormV2.builder().applicationType(ApplicationType.COUPLE)
                .coTenants(Collections.singletonList(CoTenantForm.builder().firstName("first").lastName("last").build())).build();
        application.saveStep(dbMainTenant, form);

        Mockito.verify(application).saveStep(dbMainTenant, form.getApplicationType(), Collections.emptyList(), Collections.emptyList());
    }

    @Test
    void process_whenTenantIsSameWithMail() {
        Tenant dbCoTenant = Tenant.builder().id(2L).firstName("first").lastName("last").email("email@email").build();
        Tenant dbMainTenant = Tenant.builder().apartmentSharing(
                ApartmentSharing.builder().tenants(new ArrayList<>(Collections.singletonList(dbCoTenant))).build()
        ).build();

        ApplicationFormV2 form = ApplicationFormV2.builder().applicationType(ApplicationType.COUPLE)
                .coTenants(Collections.singletonList(CoTenantForm.builder().firstName("first").lastName("last").email("email@email").build())).build();
        application.saveStep(dbMainTenant, form);

        Mockito.verify(application).saveStep(dbMainTenant, form.getApplicationType(), Collections.emptyList(), Collections.emptyList());
    }

    @Test
    void process_whenTenantIsSameWithDifferentEMail() {
        Tenant dbCoTenant = Tenant.builder().id(2L).firstName("first").lastName("last").email("email@email").build();
        Tenant dbMainTenant = Tenant.builder().apartmentSharing(
                ApartmentSharing.builder().tenants(new ArrayList<>(Collections.singletonList((dbCoTenant)))).build()
        ).build();

        ApplicationFormV2 form = ApplicationFormV2.builder().applicationType(ApplicationType.COUPLE)
                .coTenants(Collections.singletonList(CoTenantForm.builder().firstName("first").lastName("last").email("other@email").build())).build();
        when(keycloakService.createKeycloakUser("other@email")).thenReturn("new-id");
        application.saveStep(dbMainTenant, form);

        Mockito.verify(application).saveStep(dbMainTenant, form.getApplicationType(),
                Collections.singletonList(dbCoTenant),
                Collections.singletonList(CoTenantForm.builder().firstName("first").lastName("last").email("other@email").build()));
        Mockito.verify(application).linkEmailToTenants(dbMainTenant, Collections.emptyList());
    }

    @Test
    void process_whenTenantIsSameWithNewEMailPreviouslyNULL() {
        Tenant dbCoTenant = Tenant.builder().id(2L).firstName("first").lastName("last").build();
        Tenant dbMainTenant = Tenant.builder().apartmentSharing(
                ApartmentSharing.builder().tenants(new ArrayList<>(Collections.singletonList((dbCoTenant)))).build()
        ).build();

        ApplicationFormV2 form = ApplicationFormV2.builder().applicationType(ApplicationType.COUPLE)
                .coTenants(Collections.singletonList(CoTenantForm.builder().firstName("first").lastName("last").email("new@email").build())).build();
        when(keycloakService.createKeycloakUser("new@email")).thenReturn("new-id");
        application.saveStep(dbMainTenant, form);

        Mockito.verify(application).saveStep(dbMainTenant, form.getApplicationType(),
                Collections.emptyList(), Collections.emptyList());
        Mockito.verify(application).linkEmailToTenants(dbMainTenant, List.of(new ImmutablePair<>(dbCoTenant, "new@email")));
    }

    @Test
    void process_whenTenantIsNotTheSame() {
        Tenant dbCoTenant = Tenant.builder().id(2L).firstName("first").lastName("last").build();
        Tenant dbMainTenant = Tenant.builder().apartmentSharing(
                ApartmentSharing.builder().tenants(new ArrayList<>(Collections.singletonList((dbCoTenant)))).build()
        ).build();

        CoTenantForm newCoTenantForm = CoTenantForm.builder().firstName("notfirst").lastName("last").build();
        ApplicationFormV2 form = ApplicationFormV2.builder().applicationType(ApplicationType.COUPLE)
                .coTenants(new ArrayList<>(Collections.singletonList(newCoTenantForm))).build();
        application.saveStep(dbMainTenant, form);

        Mockito.verify(application).saveStep(dbMainTenant, form.getApplicationType(),
                Collections.singletonList(dbCoTenant), Collections.singletonList(newCoTenantForm));
    }

    @Test
    void saveStep_shouldRefreshLastUpdateDateForAllRetainedTenantsOnApplicationTypeChange() {
        ApartmentSharing apartmentSharing = ApartmentSharing.builder().applicationType(ApplicationType.ALONE).build();
        Tenant mainTenant = Tenant.builder().id(1L).apartmentSharing(apartmentSharing).build();
        Tenant retainedCoTenant = Tenant.builder().id(2L).apartmentSharing(apartmentSharing).build();
        apartmentSharing.setTenants(new ArrayList<>(List.of(mainTenant, retainedCoTenant)));

        when(tenantCommonRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(tenantMapper.toTenantModel(mainTenant, null)).thenReturn(TenantModel.builder().id(mainTenant.getId()).build());

        application.saveStep(mainTenant, ApplicationType.COUPLE, Collections.emptyList(), Collections.emptyList());

        verify(logService).saveApplicationTypeChangedLog(apartmentSharing.getTenants(), ApplicationType.ALONE, ApplicationType.COUPLE);
        verify(tenantCommonRepository).saveAll(apartmentSharing.getTenants());
        Assertions.assertThat(mainTenant.getLastUpdateDate()).isNotNull();
        Assertions.assertThat(retainedCoTenant.getLastUpdateDate()).isNotNull();
    }

    @Test
    void saveStep_shouldRemoveTheStudentStatementWhenLeavingAlone() {
        ApartmentSharing apartmentSharing = ApartmentSharing.builder().applicationType(ApplicationType.ALONE).build();
        Tenant mainTenant = Tenant.builder().id(1L).apartmentSharing(apartmentSharing).build();
        apartmentSharing.setTenants(new ArrayList<>(List.of(mainTenant)));

        application.saveStep(mainTenant, ApplicationType.GROUP, Collections.emptyList(), Collections.emptyList());

        verify(dasStudentStatusRemoval).removeIfPresent(mainTenant);
    }

    @Test
    void saveStep_shouldKeepTheStudentStatementWhenStayingOrBecomingAlone() {
        ApartmentSharing apartmentSharing = ApartmentSharing.builder().applicationType(ApplicationType.ALONE).build();
        Tenant mainTenant = Tenant.builder().id(1L).apartmentSharing(apartmentSharing).build();
        apartmentSharing.setTenants(new ArrayList<>(List.of(mainTenant)));

        application.saveStep(mainTenant, ApplicationType.ALONE, Collections.emptyList(), Collections.emptyList());
        apartmentSharing.setApplicationType(ApplicationType.COUPLE);
        application.saveStep(mainTenant, ApplicationType.ALONE, Collections.emptyList(), Collections.emptyList());

        verify(dasStudentStatusRemoval, never()).removeIfPresent(any());
    }
}
