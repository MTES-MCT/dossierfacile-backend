package fr.gouv.bo.design;

import fr.gouv.bo.security.UserPrincipal;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

/**
 * Renders the redesigned pages for the operators allowed by {@link DesignPreviewAccess}.
 * They can switch back to the current interface with {@code ?design=ancien} (remembered in a cookie) and
 * return with {@code ?design=nouveau}; the page is shown right away in the chosen design, without a redirect.
 * Everyone else keeps the current interface.
 */
@Component
@RequiredArgsConstructor
public class DesignPreviewInterceptor implements HandlerInterceptor {

    static final String PARAMETER = "design";
    static final String COOKIE = "bo-design";
    static final String OLD = "ancien";
    static final String NEW_DESIGN_AVAILABLE = "newDesignAvailable";
    private static final String CHOSEN_OLD_DESIGN = DesignPreviewInterceptor.class.getName() + ".chosenOldDesign";
    private static final String HOME_VIEW = "bo/index";
    private static final String PROCESS_FILE_VIEW = "bo/process-file";
    private static final Map<String, String> REDESIGNED_VIEWS = Map.ofEntries(
            Map.entry(HOME_VIEW, "bo/design/home"),
            Map.entry(PROCESS_FILE_VIEW, "bo/design/process-file"),
            Map.entry("bo/dashboard", "bo/design/dashboard"),
            Map.entry("bo/dashboard-admin", "bo/design/dashboard-admin"),
            Map.entry("bo/search", "bo/design/search"),
            Map.entry("bo/apartment-sharing-view", "bo/design/apartment-sharing-view"),
            Map.entry("bo/message", "bo/design/message"),
            Map.entry("bo/fragments/brevo-mail-history :: brevo-history", "bo/design/brevo-mail-history :: brevo-history"),
            Map.entry("bo/owners", "bo/design/owners"),
            Map.entry("bo/owner", "bo/design/owner"),
            Map.entry("bo/property", "bo/design/property"),
            Map.entry("bo/regroup-tenants", "bo/design/regroup-tenants"),
            Map.entry("bo/users", "bo/design/users"),
            Map.entry("bo/user-api", "bo/design/user-api"),
            Map.entry("bo/user-api-edit", "bo/design/user-api-edit"),
            Map.entry("bo/document-denied-options", "bo/design/document-denied-options"),
            Map.entry("bo/create-document-denied-option", "bo/design/create-document-denied-option"),
            Map.entry("bo/edit-document-denied-option", "bo/design/edit-document-denied-option"),
            Map.entry("bo/feature-flags", "bo/design/feature-flags"),
            Map.entry("bo/process-capacities", "bo/design/process-capacities"),
            Map.entry("error/error", "bo/design/error"));
    private static final int SAMPLE_QUEUE_SIZE = 1248;

    private final DesignPreviewAccess access;
    private final OperatorHomeStatsService statsService;

    @Value("${bo.design-preview.sample-data:false}")
    private boolean sampleData;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String requested = request.getParameter(PARAMETER);
        if (requested == null || !"GET".equals(request.getMethod()) || currentOperator().filter(access::isAllowed).isEmpty()) {
            return true;
        }
        boolean oldDesign = OLD.equals(requested);
        response.addCookie(cookie(oldDesign));
        request.setAttribute(CHOSEN_OLD_DESIGN, oldDesign);
        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, ModelAndView modelAndView) {
        if (modelAndView == null || modelAndView.getViewName() == null) {
            return;
        }
        String view = modelAndView.getViewName();
        if (view.startsWith("redirect:")) {
            return;
        }
        Optional<UserPrincipal> operator = currentOperator().filter(access::isAllowed);
        if (operator.isEmpty()) {
            return;
        }
        if (prefersOldDesign(request)) {
            modelAndView.addObject(NEW_DESIGN_AVAILABLE, true);
            return;
        }
        String redesigned = REDESIGNED_VIEWS.get(view);
        if (redesigned == null) {
            return;
        }
        modelAndView.setViewName(redesigned);
        if (!HOME_VIEW.equals(view) && !PROCESS_FILE_VIEW.equals(view)) {
            return;
        }
        if (HOME_VIEW.equals(view) && sampleData) {
            modelAndView.addObject("numberOfTenantsToProcess", SAMPLE_QUEUE_SIZE);
        }
        modelAndView.addObject("sampleData", sampleData);
        modelAndView.addObject("stats", sampleData
                ? statsService.sample(operator.get().getFirstName())
                : statsService.forOperator(operator.get().getId(), operator.get().getFirstName()));
    }

    private static Optional<UserPrincipal> currentOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    private static boolean prefersOldDesign(HttpServletRequest request) {
        if (request.getAttribute(CHOSEN_OLD_DESIGN) instanceof Boolean chosen) {
            return chosen;
        }
        return request.getCookies() != null && Arrays.stream(request.getCookies())
                .anyMatch(cookie -> COOKIE.equals(cookie.getName()) && OLD.equals(cookie.getValue()));
    }

    private static Cookie cookie(boolean oldDesign) {
        Cookie cookie = new Cookie(COOKIE, oldDesign ? OLD : "");
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setMaxAge(oldDesign ? (int) Duration.ofDays(90).toSeconds() : 0);
        return cookie;
    }
}
