package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public class  ReconSuccess extends ReconciliationResult {
    private final HttpStatus status;
    private final String message;
    private final String code;

    public ReconSuccess (String message, String code) {
        this.status = HttpStatus.OK;
        this.message = message;
        this.code = code;
    }

}
