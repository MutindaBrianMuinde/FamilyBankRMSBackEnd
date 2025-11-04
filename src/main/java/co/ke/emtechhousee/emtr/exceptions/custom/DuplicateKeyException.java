package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class DuplicateKeyException extends ApiException {
    public DuplicateKeyException(String message) {
        super(HttpStatus.CONFLICT, message, "DUPLICATE_RECORD_EXISTS");
    }
}

