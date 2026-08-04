package co.ke.emtechhousee.emtr.Auth.exceptions;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.UNAUTHORIZED)
public class TokenValidationException extends ApiException {
    public TokenValidationException(String message) {
        super(HttpStatus.BAD_REQUEST, message, "BAD_REQUEST_ERROR");
    }
}
