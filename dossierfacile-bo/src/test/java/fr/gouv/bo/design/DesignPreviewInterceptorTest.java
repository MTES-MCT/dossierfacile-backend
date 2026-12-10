package fr.gouv.bo.design;

import fr.gouv.bo.security.UserPrincipal;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.ModelAndView;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class DesignPreviewInterceptorTest {

    private static final Cookie OLD_DESIGN = new Cookie("bo-design", "ancien");

    private final OperatorHomeStatsService statsService = mock(OperatorHomeStatsService.class);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listedOperatorGetsTheRedesignedHomePage() {
        logIn("Alice@DossierFacile.fr");

        ModelAndView home = render(" alice@dossierfacile.fr , bob@dossierfacile.fr", "bo/index");

        assertThat(home.getViewName()).isEqualTo("bo/design/home");
        assertThat(home.getModel()).doesNotContainKey("newDesignAvailable");
    }

    @Test
    void listedOperatorGetsTheRedesignedDossierPage() {
        logIn("alice@dossierfacile.fr");

        ModelAndView dossier = render("alice@dossierfacile.fr", "bo/process-file");

        assertThat(dossier.getViewName()).isEqualTo("bo/design/process-file");
    }

    @Test
    void otherOperatorsKeepTheCurrentInterface() {
        logIn("carol@dossierfacile.fr");

        ModelAndView home = render("alice@dossierfacile.fr", "bo/index");

        assertThat(home.getViewName()).isEqualTo("bo/index");
        assertThat(home.getModel()).isEmpty();
        verifyNoInteractions(statsService);
    }

    @Test
    void emptyListGivesTheRedesignToNobody() {
        logIn("alice@dossierfacile.fr");

        assertThat(render("", "bo/index").getViewName()).isEqualTo("bo/index");
    }

    @Test
    void listedOperatorGetsTheOtherRedesignedPagesWithoutHomeStatistics() {
        logIn("alice@dossierfacile.fr");

        ModelAndView owners = render("alice@dossierfacile.fr", "bo/owners");
        ModelAndView mailHistory = render("alice@dossierfacile.fr", "bo/fragments/brevo-mail-history :: brevo-history");

        assertThat(owners.getViewName()).isEqualTo("bo/design/owners");
        assertThat(owners.getModel()).isEmpty();
        assertThat(mailHistory.getViewName()).isEqualTo("bo/design/brevo-mail-history :: brevo-history");
        verifyNoInteractions(statsService);
    }

    @Test
    void everyRedesignedViewHasItsTemplate() {
        logIn("alice@dossierfacile.fr");
        List<String> views = List.of("bo/index", "bo/process-file", "bo/dashboard", "bo/dashboard-admin", "bo/search",
                "bo/apartment-sharing-view", "bo/message", "bo/fragments/brevo-mail-history :: brevo-history", "bo/owners",
                "bo/owner", "bo/property", "bo/regroup-tenants", "bo/users", "bo/user-api", "bo/user-api-edit",
                "bo/document-denied-options", "bo/create-document-denied-option", "bo/edit-document-denied-option",
                "bo/feature-flags", "bo/process-capacities", "error/error");

        for (String view : views) {
            String redesigned = render("alice@dossierfacile.fr", view).getViewName();
            String template = redesigned.split(" :: ")[0];

            assertThat(redesigned).as(view).startsWith("bo/design/");
            assertThat(getClass().getResource("/templates/" + template + ".html")).as(template).isNotNull();
        }
    }

    @Test
    void unknownPagesAndRedirectsAreLeftAlone() {
        logIn("alice@dossierfacile.fr");

        ModelAndView redirect = render("alice@dossierfacile.fr", "redirect:/bo");
        ModelAndView other = render("alice@dossierfacile.fr", "bo/item");

        assertThat(redirect.getViewName()).isEqualTo("redirect:/bo");
        assertThat(redirect.getModel()).isEmpty();
        assertThat(other.getViewName()).isEqualTo("bo/item");
        assertThat(other.getModel()).isEmpty();
    }

    @Test
    void listedOperatorSwitchesBackToTheOldDesign() {
        logIn("alice@dossierfacile.fr");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/bo/tenant/12/processFile");
        request.setParameter("design", "ancien");
        MockHttpServletResponse response = new MockHttpServletResponse();
        DesignPreviewInterceptor interceptor = interceptor("alice@dossierfacile.fr");

        boolean proceed = interceptor.preHandle(request, response, new Object());
        ModelAndView page = new ModelAndView("bo/process-file");
        interceptor.postHandle(request, response, new Object(), page);

        assertThat(proceed).isTrue();
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getCookie("bo-design").getValue()).isEqualTo("ancien");
        assertThat(response.getCookie("bo-design").getMaxAge()).isPositive();
        assertThat(page.getViewName()).isEqualTo("bo/process-file");
        assertThat(page.getModel()).containsEntry("newDesignAvailable", true);
    }

    @Test
    void oldDesignIsKeptAndOffersTheWayBack() {
        logIn("alice@dossierfacile.fr");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/bo");
        request.setCookies(OLD_DESIGN);

        ModelAndView home = render("alice@dossierfacile.fr", request, "bo/index");
        ModelAndView other = render("alice@dossierfacile.fr", request, "bo/owners");

        assertThat(home.getViewName()).isEqualTo("bo/index");
        assertThat(home.getModel()).containsEntry("newDesignAvailable", true);
        assertThat(other.getViewName()).isEqualTo("bo/owners");
        assertThat(other.getModel()).containsEntry("newDesignAvailable", true);
    }

    @Test
    void listedOperatorReturnsToTheNewDesign() {
        logIn("alice@dossierfacile.fr");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/bo/owners");
        request.setParameter("design", "nouveau");
        request.setCookies(OLD_DESIGN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        DesignPreviewInterceptor interceptor = interceptor("alice@dossierfacile.fr");

        boolean proceed = interceptor.preHandle(request, response, new Object());
        ModelAndView page = new ModelAndView("bo/owners");
        interceptor.postHandle(request, response, new Object(), page);

        assertThat(proceed).isTrue();
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getCookie("bo-design").getMaxAge()).isZero();
        assertThat(page.getViewName()).isEqualTo("bo/design/owners");
    }

    @Test
    void switchIsIgnoredForOtherOperatorsAndForFormSubmissions() {
        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/bo");
        get.setParameter("design", "ancien");
        MockHttpServletRequest post = new MockHttpServletRequest("POST", "/bo/tenant/12/processFile");
        post.setParameter("design", "ancien");
        MockHttpServletResponse response = new MockHttpServletResponse();

        logIn("carol@dossierfacile.fr");
        assertThat(interceptor("alice@dossierfacile.fr").preHandle(get, response, new Object())).isTrue();
        logIn("alice@dossierfacile.fr");
        assertThat(interceptor("alice@dossierfacile.fr").preHandle(post, response, new Object())).isTrue();

        assertThat(response.getCookies()).isEmpty();
        assertThat(response.getRedirectedUrl()).isNull();
    }

    private DesignPreviewInterceptor interceptor(String allowedEmails) {
        return new DesignPreviewInterceptor(new DesignPreviewAccess(allowedEmails), statsService);
    }

    private ModelAndView render(String allowedEmails, String view) {
        return render(allowedEmails, new MockHttpServletRequest("GET", "/bo"), view);
    }

    private ModelAndView render(String allowedEmails, MockHttpServletRequest request, String view) {
        ModelAndView modelAndView = new ModelAndView(view);
        interceptor(allowedEmails).postHandle(request, new MockHttpServletResponse(), new Object(), modelAndView);
        return modelAndView;
    }

    private static void logIn(String email) {
        UserPrincipal operator = new UserPrincipal(1L, "Alice", email, List.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(operator, null, List.of()));
    }
}
