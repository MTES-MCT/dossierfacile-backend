package fr.dossierfacile.scheduler.tasks.tenantwarning;

import brevo.ApiException;
import brevoApi.TransactionalEmailsApi;
import brevoModel.SendSmtpEmail;
import brevoModel.SendSmtpEmailTo;
import com.google.common.base.Strings;
import fr.dossierfacile.common.entity.ConfirmationToken;
import fr.dossierfacile.common.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.apache.commons.lang3.StringUtils.isNotBlank;

@Service
@RequiredArgsConstructor
@Slf4j
public class WarningMailSender {

    private static final String TENANT_BASE_URL_KEY = "tenantBaseUrl";
    private static final String OWNER_BASE_URL_KEY = "ownerBaseUrl";

    private final TransactionalEmailsApi apiInstance;
    @Value("${tenant.base.url}")
    private String tenantBaseUrl;
    @Value("${owner.base.url}")
    private String ownerBaseUrl;
    @Value("${brevo.owner.url.domain:proprietaire.dossierfacile.fr}")
    private String sendinBlueOwnerUrlDomain;
    @Value("${brevo.template.id.first.warning.for.deletion.of.documents:58}")
    private Long templateFirstWarningForDeletionOfDocuments;
    @Value("${brevo.template.id.second.warning.for.deletion.of.documents:59}")
    private Long templateSecondWarningForDeletionOfDocuments;
    @Value("${brevo.template.id.first.warning.for.deletion.of.owner:144}")
    private Long templateFirstWarningForDeletionOfOwner;
    @Value("${brevo.template.id.second.warning.for.deletion.of.owner:146}")
    private Long templateSecondWarningForDeletionOfOwner;
    @Value("${brevo.template.id.account.deleted.owner:145}")
    private Long templateOwnerDeleted;

    public void sendEmailFirstWarningForDeletionOfDocuments(User user, ConfirmationToken confirmationToken) {
        if (isNotBlank(user.getEmail())) {
            log.info("Sending FIRST warning to tenant {}", user.getId());
            sendTenantWarningMail(user, confirmationToken, templateFirstWarningForDeletionOfDocuments);
        }
    }

    public void sendEmailSecondWarningForDeletionOfDocuments(User user, ConfirmationToken confirmationToken) {
        if (isNotBlank(user.getEmail())) {
            log.info("Sending SECOND warning to tenant {}", user.getId());
            sendTenantWarningMail(user, confirmationToken, templateSecondWarningForDeletionOfDocuments);
        }
    }

    private void sendTenantWarningMail(User user, ConfirmationToken confirmationToken, Long templateId) {
        Map<String, String> variables = new HashMap<>();
        variables.put("PRENOM", user.getFirstName());
        variables.put("NOM", Strings.isNullOrEmpty(user.getPreferredName()) ? user.getLastName() : user.getPreferredName());
        variables.put("confirmToken", confirmationToken.getToken());
        variables.put(TENANT_BASE_URL_KEY, tenantBaseUrl);
        variables.put("TENANT_ID", user.getId().toString());
        try {
            sendWarningMail(user, templateId, variables);
        } catch (ApiException e) {
            if (isRetryable(e)) {
                // Propagate so that the tenant is not marked as warned and the email is retried on the next run
                throw new RetryableMailDeliveryException(
                        "Brevo failed to send warning template " + templateId + " to tenant " + user.getId()
                                + " (httpCode " + e.getCode() + "): " + describeCause(e),
                        e.getCode(), e);
            }
            // The error is tied to this recipient (invalid address, for instance), so retrying would fail again
            logBrevoApiError("sendWarningMail", user.getId(), templateId, e);
        }
    }

    private void sendOwnerWarningMail(User user, ConfirmationToken confirmationToken, Long templateId) {
        Map<String, String> variables = new HashMap<>();
        variables.put("PRENOM", user.getFirstName());
        variables.put("NOM", Strings.isNullOrEmpty(user.getPreferredName()) ? user.getLastName() : user.getPreferredName());
        variables.put("confirmToken", confirmationToken.getToken());
        variables.put(OWNER_BASE_URL_KEY, ownerBaseUrl);
        try {
            sendWarningMail(user, templateId, variables);
        } catch (ApiException e) {
            logBrevoApiError("sendWarningMail", user.getId(), templateId, e);
        }
    }

    /**
     * Returns true when the failure would hit every tenant, not only this one, so the email is worth retrying.
     */
    static boolean isRetryable(ApiException e) {
        int code = e.getCode();
        return code == 0 || code == 401 || code == 403 || code == 404 || code == 429 || code >= 500;
    }

    private static String describeCause(ApiException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        String description = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        return isNotBlank(e.getResponseBody()) ? description + " - " + e.getResponseBody() : description;
    }

    private void sendWarningMail(User user, Long templateId, Map<String, String> variables) throws ApiException {

        SendSmtpEmailTo sendSmtpEmailTo = new SendSmtpEmailTo();
        sendSmtpEmailTo.setEmail(user.getEmail());
        if (!Strings.isNullOrEmpty(user.getFullName())) {
            sendSmtpEmailTo.setName(user.getFullName());
        }

        SendSmtpEmail sendSmtpEmail = new SendSmtpEmail();
        sendSmtpEmail.templateId(templateId);
        sendSmtpEmail.params(variables);
        sendSmtpEmail.to(Collections.singletonList(sendSmtpEmailTo));

        apiInstance.sendTransacEmail(sendSmtpEmail);
    }

    public void sendEmailFirstWarningForDeletionOfOwner(User user, ConfirmationToken confirmationToken) {
        if (isNotBlank(user.getEmail())) {
            log.info("Sending FIRST warning to owner {}", user.getId());
            sendOwnerWarningMail(user, confirmationToken, templateFirstWarningForDeletionOfOwner);
        }
    }

    public void sendEmailSecondWarningForDeletionOfOwner(User user, ConfirmationToken confirmationToken) {
        if (isNotBlank(user.getEmail())) {
            log.info("Sending SECOND warning to owner {}", user.getId());
            sendOwnerWarningMail(user, confirmationToken, templateSecondWarningForDeletionOfOwner);
        }
    }

    public void sendEmailOwnerDeleted(User user) {
        if (isEmpty(user.getEmail())) {
            return;
        }
        log.info("Sending deletion confirmation email to {} (id: {})", user.getEmail(), user.getId());
        Map<String, String> variables = new HashMap<>();
        // Brevo rejects the email when params is empty, so a missing name is sent as an empty string
        variables.put("PRENOM", Strings.nullToEmpty(user.getFirstName()));
        variables.put("NOM", Strings.nullToEmpty(
                Strings.isNullOrEmpty(user.getPreferredName()) ? user.getLastName() : user.getPreferredName()));

        SendSmtpEmailTo sendSmtpEmailTo = new SendSmtpEmailTo();
        sendSmtpEmailTo.setEmail(user.getEmail());
        if (!Strings.isNullOrEmpty(user.getFullName())) {
            sendSmtpEmailTo.setName(user.getFullName());
        }

        SendSmtpEmail sendSmtpEmail = new SendSmtpEmail();
        sendSmtpEmail.templateId(templateOwnerDeleted);
        sendSmtpEmail.params(variables);
        sendSmtpEmail.to(Collections.singletonList(sendSmtpEmailTo));

        try {
            apiInstance.sendTransacEmail(sendSmtpEmail);
            log.info("Deletion confirmation email sent successfully to {}", user.getEmail());
        } catch (ApiException e) {
            // Log the error but don't throw - email is best-effort and should not affect the deletion
            logBrevoApiError("sendEmailOwnerDeleted", user.getId(), templateOwnerDeleted, e);
        }
    }

    private static boolean isInvalidRecipient(ApiException e) {
        return e.getCode() == 400 && e.getResponseBody() != null && e.getResponseBody().contains("email is not valid in to");
    }

    private void logBrevoApiError(String method, Long userId, Long templateId, ApiException e) {
        if (isInvalidRecipient(e)) {
            // A single ERROR log marks the whole task as failed, which one malformed address does not justify
            log.warn("Brevo rejected the email address in {} - userId: {}, templateId: {}, responseBody: {}",
                    method, userId, templateId, e.getResponseBody());
            return;
        }
        log.error("Brevo API error in {} - userId: {}, templateId: {}, httpCode: {}, responseBody: {}",
                method,
                userId,
                templateId,
                e.getCode(),
                e.getResponseBody(),
                e);
    }
}
