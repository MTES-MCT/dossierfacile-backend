package fr.dossierfacile.api.front.das.studentstatus;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** API Particulier found no student for the FranceConnect identity (code 25003). */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class StudentUnknownToMesrException extends RuntimeException {
    public StudentUnknownToMesrException(String message) {
        super(message);
    }
}
