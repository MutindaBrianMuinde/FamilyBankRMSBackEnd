package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class PreviewTransactionsNotFoundException extends RuntimeException {
    public PreviewTransactionsNotFoundException(String message) {
        super(message);
    }
}

