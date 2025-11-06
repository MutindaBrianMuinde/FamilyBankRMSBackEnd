package co.ke.emtechhousee.emtr.exceptions.custom;

import org.springframework.http.HttpStatus;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;

public class InvalidTemplateException extends ApiException {
    public InvalidTemplateException(String message) {
        super(HttpStatus.BAD_REQUEST, message, "INVALID_TEMPLATE_FORMAT");
    }
}
