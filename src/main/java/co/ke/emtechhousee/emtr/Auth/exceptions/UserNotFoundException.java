package co.ke.emtechhousee.emtr.Auth.exceptions;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class UserNotFoundException extends ApiException {
    public UserNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message, "USER_NOT_FOUND");
    }
}
