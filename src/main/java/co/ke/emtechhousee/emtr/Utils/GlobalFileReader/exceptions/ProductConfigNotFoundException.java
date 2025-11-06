package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class ProductConfigNotFoundException extends RuntimeException {
    public ProductConfigNotFoundException(String message) {
        super(message);
    }
}

