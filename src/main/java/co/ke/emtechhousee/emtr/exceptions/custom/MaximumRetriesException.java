package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class MaximumRetriesException extends ApiException {
    public MaximumRetriesException(){
        super(HttpStatus.TOO_MANY_REQUESTS, "Maximum retries reached. Kindly retry again later", "MAXIMUM_OTP_RETRIES_EXCEEDED");
    }
}
