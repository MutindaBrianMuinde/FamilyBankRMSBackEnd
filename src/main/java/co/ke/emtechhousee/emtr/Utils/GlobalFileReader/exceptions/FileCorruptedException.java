package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a file is found and opened but its contents are structurally
 * invalid – e.g. an amount column contains text, a numeric cell holds NaN,
 * or a required column value cannot be parsed.
 */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class FileCorruptedException extends RuntimeException {

    public FileCorruptedException(String message) {
        super(message);
    }

    public FileCorruptedException(String message, Throwable cause) {
        super(message, cause);
    }
}
