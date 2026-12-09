package fr.dossierfacile.scheduler.tasks.tenantwarning;

import brevo.ApiException;
import brevoApi.TransactionalEmailsApi;
import fr.dossierfacile.common.entity.ConfirmationToken;
import fr.dossierfacile.common.entity.Owner;
import fr.dossierfacile.common.entity.Tenant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WarningMailSenderTest {

    private final TransactionalEmailsApi brevo = mock(TransactionalEmailsApi.class);
    private final WarningMailSender sender = new WarningMailSender(brevo);
    private final ConfirmationToken token = mock(ConfirmationToken.class);
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        tenant = new Tenant();
        tenant.setId(42L);
        tenant.setEmail("tenant@example.com");
        when(token.getToken()).thenReturn("token");
    }

    @Test
    void should_propagate_a_timeout_so_that_the_warning_is_retried() throws ApiException {
        // The Brevo SDK wraps network errors in an ApiException with httpCode 0
        when(brevo.sendTransacEmail(any())).thenThrow(new ApiException(new SocketTimeoutException("timeout")));

        assertThatThrownBy(() -> sender.sendEmailFirstWarningForDeletionOfDocuments(tenant, token))
                .isInstanceOf(RetryableMailDeliveryException.class)
                .hasMessageContaining("tenant 42")
                .hasMessageContaining("SocketTimeoutException: timeout");
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void should_propagate_rate_limiting_and_server_errors(int httpCode) throws ApiException {
        when(brevo.sendTransacEmail(any())).thenThrow(new ApiException(httpCode, "error"));

        assertThatThrownBy(() -> sender.sendEmailSecondWarningForDeletionOfDocuments(tenant, token))
                .isInstanceOf(RetryableMailDeliveryException.class)
                .satisfies(e -> assertThat(((RetryableMailDeliveryException) e).getHttpCode()).isEqualTo(httpCode));
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404})
    void should_propagate_account_configuration_errors_so_that_tenants_are_not_marked_as_warned(int httpCode)
            throws ApiException {
        // A rejected API key or an unknown template fails for every tenant, not only this one
        when(brevo.sendTransacEmail(any()))
                .thenThrow(new ApiException(httpCode, "error", null, "{\"code\":\"unauthorized\"}"));

        assertThatThrownBy(() -> sender.sendEmailFirstWarningForDeletionOfDocuments(tenant, token))
                .isInstanceOf(RetryableMailDeliveryException.class)
                .hasMessageContaining("httpCode " + httpCode)
                .hasMessageContaining("unauthorized")
                .satisfies(e -> assertThat(((RetryableMailDeliveryException) e).getHttpCode()).isEqualTo(httpCode));
    }

    @Test
    void should_not_retry_errors_tied_to_the_recipient() throws ApiException {
        // Brevo answers 400 for an invalid recipient address
        when(brevo.sendTransacEmail(any())).thenThrow(new ApiException(400, "error"));

        assertThatCode(() -> sender.sendEmailFirstWarningForDeletionOfDocuments(tenant, token))
                .doesNotThrowAnyException();
    }

    @Test
    void should_keep_owner_warnings_best_effort() throws ApiException {
        Owner owner = new Owner();
        owner.setId(7L);
        owner.setEmail("owner@example.com");
        when(brevo.sendTransacEmail(any())).thenThrow(new ApiException(new SocketTimeoutException("timeout")));

        assertThatCode(() -> sender.sendEmailFirstWarningForDeletionOfOwner(owner, token))
                .doesNotThrowAnyException();
    }
}
