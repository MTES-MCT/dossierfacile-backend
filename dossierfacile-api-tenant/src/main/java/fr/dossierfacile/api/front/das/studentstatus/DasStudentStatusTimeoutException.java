package fr.dossierfacile.api.front.das.studentstatus;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Keycloak, API Particulier or the MESR behind it did not answer in time. The tenant may try again. */
@ResponseStatus(HttpStatus.GATEWAY_TIMEOUT)
public class DasStudentStatusTimeoutException extends RuntimeException {
    public DasStudentStatusTimeoutException(String message) {
        super(message);
    }
}
