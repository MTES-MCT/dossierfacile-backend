package fr.dossierfacile.api.front.controller.registerController;

import fr.dossierfacile.api.front.TestApplication;
import fr.dossierfacile.api.front.config.MethodSecurityConfig;
import fr.dossierfacile.api.front.config.ResourceServerConfig;
import fr.dossierfacile.api.front.das.studentstatus.DasStudentStatusFetchService;
import fr.dossierfacile.api.front.controller.RegisterController;
import fr.dossierfacile.api.front.mapper.TenantMapperImpl;
import fr.dossierfacile.api.front.register.form.tenant.DocumentFinancialForm;
import fr.dossierfacile.api.front.register.form.tenant.DocumentResidencyForm;
import fr.dossierfacile.api.front.repository.FileRepository;
import fr.dossierfacile.api.front.security.interfaces.AuthenticationFacade;
import fr.dossierfacile.api.front.service.interfaces.TenantPermissionsService;
import fr.dossierfacile.api.front.service.interfaces.TenantService;
import fr.dossierfacile.api.front.validator.NumberOfPagesValidator;
import fr.dossierfacile.api.front.validator.tenant.application.ApplicationRegistrationValidator;
import fr.dossierfacile.common.config.GlobalExceptionHandler;
import fr.dossierfacile.common.service.FileUploadPreprocessor;
import fr.dossierfacile.common.service.interfaces.LogService;
import fr.dossierfacile.parameterizedtest.ArgumentBuilder;
import fr.dossierfacile.parameterizedtest.ControllerParameter;
import fr.dossierfacile.parameterizedtest.ParameterizedTestHelper;
import fr.dossierfacile.common.service.interfaces.OperatorReviewPolicy;
import fr.dossierfacile.common.service.interfaces.LotteryTicketService;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockPart;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import javax.annotation.PostConstruct;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@WebMvcTest(RegisterController.class)
@ActiveProfiles("test")
@ContextConfiguration(classes = {
        TestApplication.class,
        TenantMapperImpl.class,
        GlobalExceptionHandler.class,
        NumberOfPagesValidator.class,
        ResourceServerConfig.class,
        MethodSecurityConfig.class
}
)
@TestPropertySource(properties = {"dossierfacile.common.global.exception.handler=true"})
class RegisterControllerTest {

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
    private TenantPermissionsService tenantPermissionsService;

    @MockitoBean
    private FileUploadPreprocessor fileUploadPreprocessor;

    @MockitoBean
    private ApplicationRegistrationValidator applicationRegistrationValidator;

    // Référence statique pour les paramètres de test
    private static RegisterControllerTest self;

    @PostConstruct
    void setSelf() {
        self = this;
    }

    @Nested
    class DocumentFinancialTest {

        private record DocumentFinancialParameter(DocumentFinancialForm documentFinancialForm) {
        }

        static List<Arguments> provideDocumentFinancialParameter() {
            SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor jwtTokenWithDossier = jwt().authorities(new SimpleGrantedAuthority("SCOPE_dossier"));

            return ArgumentBuilder.buildListOfArguments(
                    Pair.of("Should respond 401 when not jwt is passed",
                            new ControllerParameter<>(
                                    null,
                                    401,
                                    null,
                                    null,
                                    Collections.emptyList()
                            )
                    ),
                    Pair.of("Should respond 400 when document financial form missing noDocument",
                            new ControllerParameter<>(
                                    new DocumentFinancialParameter(Helper.invalidDocumentBecauseNoDocument()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors[0]").value("noDocument: must not be null")
                                    )
                            )
                    ),
                    Pair.of("Should respond 400 when document financial form wrong type",
                            new ControllerParameter<>(
                                    new DocumentFinancialParameter(Helper.invalidDocumentBecauseWrongType()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors").value(hasItem(
                                                    "typeDocumentFinancial: must be one of [SALARY, SOCIAL_SERVICE, RENT, PENSION, SCHOLARSHIP, NO_INCOME]"))
                                    )
                            )
                    ),
                    Pair.of("Should respond 400 when document financial form wrong step",
                            new ControllerParameter<>(
                                    new DocumentFinancialParameter(Helper.invalidDocumentBecauseWrongStep()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors")
                                                    .value(hasItem("categoryStep: PENSION_NO_STATEMENT is not valid for document sub category SALARY"))
                                    )
                            )
                    ),
                    Pair.of("Should respond 400 when document financial form no step",
                            new ControllerParameter<>(
                                    new DocumentFinancialParameter(Helper.invalidDocumentBecauseNoStep()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors")
                                                    .value(hasItem("categoryStep: For document sub category SCHOLARSHIP category step has to be null"))
                                    )
                            )
                    ),
                    Pair.of("Should respond 403 when tenant has no permission on requested tenantId",
                            new ControllerParameter<>(
                                    new DocumentFinancialParameter(Helper.documentFinancialFormWithUnauthorizedTenantId()),
                                    403,
                                    jwtTokenWithDossier,
                                    (v) -> {
                                        when(self.tenantPermissionsService.canAccess(any(), eq(99L))).thenReturn(false);
                                        return v;
                                    },
                                    Collections.emptyList()
                            )
                    )
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("provideDocumentFinancialParameter")
        void parameterizedTests(ControllerParameter<DocumentFinancialParameter> parameter) throws Exception {
            List<MockPart> parts = new ArrayList<>();
            if (parameter.getParameterData() != null) {
                var documentFinancialForm = parameter.getParameterData().documentFinancialForm;
                Field[] fields = documentFinancialForm.getClass().getDeclaredFields();
                Arrays.stream(fields).map(field -> {
                    field.setAccessible(true);
                    try {
                        if (field.get(documentFinancialForm) != null) {
                            return new MockPart(field.getName(), field.get(documentFinancialForm).toString().getBytes(StandardCharsets.UTF_8));
                        }
                    } catch (IllegalAccessException e) {
                        System.err.println(e.getMessage());
                    }
                    return null;
                }).filter(Objects::nonNull).forEach(parts::add);
            }

            MockPart[] arrayOfParts = parts.toArray(new MockPart[0]);

            var mockMvcRequestBuilder = multipart("/api/register/documentFinancial");

            if (arrayOfParts.length > 0) {
                mockMvcRequestBuilder.part(arrayOfParts);
            }

            mockMvcRequestBuilder.contentType(MediaType.MULTIPART_FORM_DATA_VALUE);

            ParameterizedTestHelper.runControllerTest(
                    mockMvc,
                    mockMvcRequestBuilder,
                    parameter
            );
        }

    }

    @Nested
    class DocumentResidencyTest {

        private record DocumentResidencyParameter(DocumentResidencyForm documentResidencyForm) {
        }

        static List<Arguments> provideDocumentResidencyParameter() {
            SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor jwtTokenWithDossier = jwt().authorities(new SimpleGrantedAuthority("SCOPE_dossier"));

            return ArgumentBuilder.buildListOfArguments(
                    Pair.of("Should respond 401 when no jwt is passed",
                            new ControllerParameter<>(
                                    null,
                                    401,
                                    null,
                                    null,
                                    Collections.emptyList()
                            )
                    ),
                    Pair.of("Should respond 400 when document residency form wrong type",
                            new ControllerParameter<>(
                                    new DocumentResidencyParameter(Helper.invalidDocumentResidencyBecauseWrongType()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors").value(hasItem(
                                                    "typeDocumentResidency: must be one of [TENANT, OWNER, GUEST, GUEST_COMPANY, GUEST_ORGANISM, SHORT_TERM_RENTAL, OTHER_RESIDENCY]"))
                                    )
                            )
                    ),
                    Pair.of("Should respond 400 when document residency form wrong step",
                            new ControllerParameter<>(
                                    new DocumentResidencyParameter(Helper.invalidDocumentResidencyBecauseWrongStep()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors").value(hasItem("categoryStep: GUEST_PROOF is not valid for document sub category TENANT"))
                                    )
                            )
                    ),
                    Pair.of("Should respond 400 when document residency form no step",
                            new ControllerParameter<>(
                                    new DocumentResidencyParameter(Helper.invalidDocumentResidencyBecauseNoStep()),
                                    400,
                                    jwtTokenWithDossier,
                                    null,
                                    List.of(
                                            jsonPath("$.errors").isArray(),
                                            jsonPath("$.errors").value(hasItem("categoryStep: For document sub category TENANT category step can not be null"))
                                    )
                            )
                    )
            );
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("provideDocumentResidencyParameter")
        void parameterizedTests(ControllerParameter<DocumentResidencyParameter> parameter) throws Exception {
            List<MockPart> parts = new ArrayList<>();
            if (parameter.getParameterData() != null) {
                var documentResidencyForm = parameter.getParameterData().documentResidencyForm;
                Field[] fields = documentResidencyForm.getClass().getDeclaredFields();
                Arrays.stream(fields).map(field -> {
                    field.setAccessible(true);
                    try {
                        if (field.get(documentResidencyForm) != null) {
                            return new MockPart(field.getName(), field.get(documentResidencyForm).toString().getBytes(StandardCharsets.UTF_8));
                        }
                    } catch (IllegalAccessException e) {
                        System.err.println(e.getMessage());
                    }
                    return null;
                }).filter(Objects::nonNull).forEach(parts::add);
            }

            MockPart[] arrayOfParts = parts.toArray(new MockPart[0]);

            var mockMvcRequestBuilder = multipart("/api/register/documentResidency");

            if (arrayOfParts.length > 0) {
                mockMvcRequestBuilder.part(arrayOfParts);
            }

            mockMvcRequestBuilder.contentType(MediaType.MULTIPART_FORM_DATA_VALUE);

            ParameterizedTestHelper.runControllerTest(
                    mockMvc,
                    mockMvcRequestBuilder,
                    parameter
            );
        }

    }

}
