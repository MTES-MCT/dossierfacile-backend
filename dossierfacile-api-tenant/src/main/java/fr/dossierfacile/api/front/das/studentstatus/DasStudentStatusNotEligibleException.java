package fr.dossierfacile.api.front.das.studentstatus;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The tenant cannot use the feature (see {@link DasStudentStatusEligibility} for the rules). */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class DasStudentStatusNotEligibleException extends RuntimeException {
    public DasStudentStatusNotEligibleException(String message) {
        super(message);
    }
}
