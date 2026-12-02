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
import java.util.Optional;

/**
 * Lets an operator try one of the redesign proposals. The current interface stays the default:
 * a proposal is only rendered for the browser that asked for it with {@code ?design=<key>}.
 */
@Component
@RequiredArgsConstructor
public class DesignPreviewInterceptor implements HandlerInterceptor {

    static final String PARAMETER = "design";
    static final String COOKIE = "bo-design";
    private static final String REQUEST_ATTRIBUTE = DesignPreviewInterceptor.class.getName() + ".design";
    private static final String HOME_VIEW = "bo/index";
    private static final String PROCESS_FILE_VIEW = "bo/process-file";
    private static final int SAMPLE_QUEUE_SIZE = 1248;

    private final OperatorHomeStatsService statsService;

    @Value("${bo.design-preview.sample-data:false}")
    private boolean sampleData;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String requested = request.getParameter(PARAMETER);
        Optional<BoDesign> design;
        if (requested != null) {
            design = BoDesign.fromKey(requested);
            response.addCookie(cookie(design));
        } else {
            design = readCookie(request);
        }
        design.ifPresent(value -> request.setAttribute(REQUEST_ATTRIBUTE, value));
        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler, ModelAndView modelAndView) {
        if (modelAndView == null || modelAndView.getViewName() == null) {
            return;
        }
        if (!(request.getAttribute(REQUEST_ATTRIBUTE) instanceof BoDesign design)) {
            return;
        }
        String view = modelAndView.getViewName();
        if (HOME_VIEW.equals(view)) {
            modelAndView.setViewName("bo/design/home-" + design.getKey());
            if (sampleData) {
                modelAndView.addObject("numberOfTenantsToProcess", SAMPLE_QUEUE_SIZE);
            }
        } else if (PROCESS_FILE_VIEW.equals(view)) {
            modelAndView.setViewName("bo/design/process-file");
        } else {
            return;
        }
        modelAndView.addObject("design", design.getKey());
        modelAndView.addObject("designs", BoDesign.values());
        modelAndView.addObject("sampleData", sampleData);
        currentOperator().ifPresent(operator -> modelAndView.addObject("stats", sampleData
                ? statsService.sample(operator.getFirstName())
                : statsService.forOperator(operator.getId(), operator.getFirstName())));
    }

    private static Optional<UserPrincipal> currentOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal) {
            return Optional.of(principal);
        }
        return Optional.empty();
    }

    private static Optional<BoDesign> readCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return Optional.empty();
        }
        return Arrays.stream(request.getCookies())
                .filter(cookie -> COOKIE.equals(cookie.getName()))
                .findFirst()
                .flatMap(cookie -> BoDesign.fromKey(cookie.getValue()));
    }

    private static Cookie cookie(Optional<BoDesign> design) {
        Cookie cookie = new Cookie(COOKIE, design.map(BoDesign::getKey).orElse(""));
        cookie.setPath("/");
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setMaxAge(design.isPresent() ? (int) Duration.ofDays(90).toSeconds() : 0);
        return cookie;
    }
}
