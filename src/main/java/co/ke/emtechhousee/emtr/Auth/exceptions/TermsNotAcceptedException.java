package co.ke.emtechhousee.emtr.Auth.exceptions;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class TermsNotAcceptedException extends ApiException {

    public TermsNotAcceptedException() {
        super(HttpStatus.FORBIDDEN, "Please accept the terms and conditions before proceeding.", "TERMS_NOT_ACCEPTED");
    }
}
