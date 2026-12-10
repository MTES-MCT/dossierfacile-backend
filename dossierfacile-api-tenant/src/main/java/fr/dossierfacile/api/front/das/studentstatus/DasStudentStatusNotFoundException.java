package fr.dossierfacile.api.front.das.studentstatus;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** The tenant has no student status statement to remove. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class DasStudentStatusNotFoundException extends RuntimeException {
    public DasStudentStatusNotFoundException() {
        super("No student status statement on the PROFESSIONAL document");
    }
}
