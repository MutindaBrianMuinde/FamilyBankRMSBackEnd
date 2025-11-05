package co.ke.emtechhousee.emtr.Auth.exceptions;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class ForbiddenOperationException extends ApiException {
    public ForbiddenOperationException(String message) {
        super(HttpStatus.FORBIDDEN, message, "FORBIDDEN_OPERATION_ERROR");
    }
}
