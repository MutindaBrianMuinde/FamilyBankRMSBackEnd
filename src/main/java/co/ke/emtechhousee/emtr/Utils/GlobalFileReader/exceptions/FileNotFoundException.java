package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;


public class FileNotFoundException extends ApiException {
    public FileNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message, "FILE_NOT_FOUND");
    }
}
