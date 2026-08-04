package co.ke.emtechhousee.emtr.exceptions.custom;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import org.springframework.http.HttpStatus;

public class MakerCheckerFailException extends ApiException {
    public MakerCheckerFailException(){
        super(HttpStatus.FORBIDDEN, "You cannot verify an action or item you created/initiated", "INVALID_MAKER_CHECKER_ACTION");
    }
}
