package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
public class FileReaderException extends RuntimeException {
    public FileReaderException(String message) {
        super(message);
    }
}
