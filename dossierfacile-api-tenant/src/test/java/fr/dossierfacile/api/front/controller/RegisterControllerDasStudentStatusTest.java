package fr.dossierfacile.api.front.controller;

import fr.dossierfacile.api.front.TestApplication;
import fr.dossierfacile.api.front.config.ResourceServerConfig;
import fr.dossierfacile.api.front.das.studentstatus.ApiParticulierException;
import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusFetchModel;
import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusFetchService;
import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusNotEligibleException;
import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusNotFoundException;
import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusTimeoutException;
import fr.dossierfacile.api.front.das.studentstatus.FranceConnectTokenUnavailableException;
import fr.dossierfacile.api.front.das.studentstatus.NoAdmissionException;
import fr.dossierfacile.api.front.das.studentstatus.StudentUnknownToMesrException;
import fr.dossierfacile.api.front.mapper.TenantMapperImpl;
import fr.dossierfacile.api.front.model.tenant.TenantModel;
import fr.dossierfacile.api.front.repository.FileRepository;
import fr.dossierfacile.api.front.security.interfaces.AuthenticationFacade;
import fr.dossierfacile.api.front.service.interfaces.TenantService;
import fr.dossierfacile.api.front.validator.NumberOfPagesValidator;
import fr.dossierfacile.api.front.validator.tenant.application.ApplicationRegistrationValidator;
import fr.dossierfacile.common.config.GlobalExceptionHandler;
import fr.dossierfacile.common.entity.Tenant;
import fr.dossierfacile.common.service.FileUploadPreprocessor;
import fr.dossierfacile.common.service.interfaces.LogService;
import fr.dossierfacile.common.service.interfaces.LotteryTicketService;
import fr.dossierfacile.common.service.interfaces.OperatorReviewPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HTTP codes of the student status endpoints, as listed in docs/das-student-status.md. */
@WebMvcTest(RegisterController.class)
@ActiveProfiles("test")
@ContextConfiguration(classes = {
        TestApplication.class,
        TenantMapperImpl.class,
        GlobalExceptionHandler.class,
        NumberOfPagesValidator.class,
        ResourceServerConfig.class
})
@TestPropertySource(properties = {"dossierfacile.common.global.exception.handler=true"})
class RegisterControllerDasStudentStatusTest {

    private static final String PATH = "/api/register/documentProfessional/dasStudentStatus";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OperatorReviewPolicy operatorReviewPolicy;
    @MockitoBean
    private LotteryTicketService lotteryTicketService;
    @MockitoBean
    private DasStudentStatusFetchService dasStudentStatusFetchService;
    @MockitoBean
    private TenantService tenantService;
    @MockitoBean
    private AuthenticationFacade authenticationFacade;
    @MockitoBean
    private LogService logService;
    @MockitoBean
    private FileRepository fileRepository;
    @MockitoBean
    private JwtDecoder jwtDecoder;
    @MockitoBean
    private FileUploadPreprocessor fileUploadPreprocessor;
    @MockitoBean
    private ApplicationRegistrationValidator applicationRegistrationValidator;

    private final Tenant tenant = Tenant.builder().id(42L).build();

    @BeforeEach
    void setUp() {
        when(authenticationFacade.getLoggedTenant()).thenReturn(tenant);
        when(authenticationFacade.getTokenValue()).thenReturn("user-jwt");
    }

    @Test
    void fetchWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(post(PATH)).andExpect(status().isUnauthorized());

        verify(dasStudentStatusFetchService, never()).fetchAndSaveStudentDocument(any(), any());
    }

    @Test
    void fetchReturnsTheStatement() throws Exception {
        when(dasStudentStatusFetchService.fetchAndSaveStudentDocument(tenant, "user-jwt"))
                .thenReturn(new DasStudentStatusFetchModel(TenantModel.builder().id(42L).build(), "Camille DUPONT", List.of()));

        mockMvc.perform(post(PATH).with(dossierScope()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenant.id").value(42))
                .andExpect(jsonPath("$.holderName").value("Camille DUPONT"));
    }

    static Stream<Arguments> fetchFailures() {
        return Stream.of(
                Arguments.of(new DasStudentStatusNotEligibleException("not eligible"), 403),
                Arguments.of(new StudentUnknownToMesrException("unknown"), 404),
                Arguments.of(new FranceConnectTokenUnavailableException("expired"), 409),
                Arguments.of(new NoAdmissionException("no admission"), 422),
                Arguments.of(new ApiParticulierException("bad gateway"), 502),
                Arguments.of(new DasStudentStatusTimeoutException("timeout"), 504));
    }

    @ParameterizedTest(name = "{0} gives {1}")
    @MethodSource("fetchFailures")
    void fetchFailureGivesItsHttpStatus(RuntimeException failure, int expectedStatus) throws Exception {
        when(dasStudentStatusFetchService.fetchAndSaveStudentDocument(tenant, "user-jwt")).thenThrow(failure);

        mockMvc.perform(post(PATH).with(dossierScope())).andExpect(status().is(expectedStatus));
    }

    @Test
    void removeReturnsTheTenant() throws Exception {
        when(dasStudentStatusFetchService.removeDasStudentStatus(tenant)).thenReturn(TenantModel.builder().id(42L).build());

        mockMvc.perform(delete(PATH).with(dossierScope()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42));
    }

    @Test
    void removeWithoutStatementIsNotFound() throws Exception {
        when(dasStudentStatusFetchService.removeDasStudentStatus(tenant)).thenThrow(new DasStudentStatusNotFoundException());

        mockMvc.perform(delete(PATH).with(dossierScope())).andExpect(status().isNotFound());
    }

    private static JwtRequestPostProcessor dossierScope() {
        return jwt().authorities(new SimpleGrantedAuthority("SCOPE_dossier"));
    }
}
