package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class InvalidConfigException extends ApiException {
    public InvalidConfigException(String message) {
        super(HttpStatus.NOT_ACCEPTABLE, message, "ENGINE_CONFIGURATION_ERROR");
    }
}
