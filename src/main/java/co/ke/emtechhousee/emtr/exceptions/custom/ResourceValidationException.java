package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class ResourceValidationException extends ApiException {
    public ResourceValidationException(String message) {
        super(HttpStatus.BAD_REQUEST, message, "BAD_REQUEST_ERROR");
    }
}
