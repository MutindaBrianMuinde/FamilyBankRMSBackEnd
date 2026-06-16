package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class ProductConfigNotFoundException extends ApiException {
    public ProductConfigNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message, "PRODUCT CONFIG ERROR");
    }
}

