package fr.dossierfacile.api.front.das.studentstatus;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The student exists but API Particulier returned no admission at all: nothing to attest. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class NoAdmissionException extends RuntimeException {
    public NoAdmissionException(String message) {
        super(message);
    }
}
