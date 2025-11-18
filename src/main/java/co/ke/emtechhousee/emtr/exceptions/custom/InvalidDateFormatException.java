package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class InvalidDateFormatException extends ApiException {
    public InvalidDateFormatException() {
        super(HttpStatus.NOT_ACCEPTABLE, "Invalid date format. Please use yyyy-MM-dd", "NOT_ACCEPTABLE DATE FORMAT");
    }
}

