package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class AccesDeniedException extends ApiException {
    public AccesDeniedException(HttpStatus status, String message, String errorCode) {
        super(status, message, errorCode);
    }
}
