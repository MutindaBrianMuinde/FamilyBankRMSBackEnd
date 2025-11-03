package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.ExceptionHandler;

import co.ke.emtechhousee.emtr.CustomerExceptions.GenericException;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Controller.SubsidiaryConfigController;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class SubsidiaryExceptionHandler {

    @ExceptionHandler(GenericException.class)
    public ResponseEntity<SubsidiaryConfigController.resp> handleGenericException(GenericException ex) {
        return ResponseEntity
                .status(400)
                .body(new SubsidiaryConfigController.resp(ex.getMessage(), 400));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<SubsidiaryConfigController.resp> handleValidationExceptions(MethodArgumentNotValidException ex) {
        String errorMessage = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("Validation error");
        return ResponseEntity
                .status(400)
                .body(new SubsidiaryConfigController.resp(errorMessage, 400));
    }
}

