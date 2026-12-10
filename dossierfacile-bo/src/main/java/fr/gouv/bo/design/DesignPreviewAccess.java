package fr.gouv.bo.design;

import fr.gouv.bo.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The redesigned interface is only shown to the operators whose email is listed in
 * {@code bo.new-features-preview.allowed-emails} (comma-separated). An empty list gives it to nobody.
 */
@Component
public class DesignPreviewAccess {

    private final Set<String> allowedEmails;

    public DesignPreviewAccess(@Value("${bo.new-features-preview.allowed-emails:}") String allowedEmails) {
        this.allowedEmails = Arrays.stream(allowedEmails.split(","))
                .map(DesignPreviewAccess::normalize)
                .filter(email -> !email.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAllowed(UserPrincipal operator) {
        return operator != null && operator.getEmail() != null && allowedEmails.contains(normalize(operator.getEmail()));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
