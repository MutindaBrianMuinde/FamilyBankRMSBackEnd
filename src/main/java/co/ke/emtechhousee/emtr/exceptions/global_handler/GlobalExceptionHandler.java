package co.ke.emtechhousee.emtr.exceptions.global_handler;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.MailServiceException;
import co.ke.emtechhousee.emtr.exceptions.dto.ErrorResponse;
import jakarta.persistence.PersistenceException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.messaging.handler.annotation.support.MethodArgumentTypeMismatchException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;


import java.time.OffsetDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        return buildResponse(ex.getStatus(), ex.getMessage(), ex.getErrorCode());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        String message = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining(", "));
        return buildResponse(HttpStatus.BAD_REQUEST, message, "VALIDATION_ERROR");
    }

    @ExceptionHandler(MailServiceException.class)
    public ResponseEntity<ErrorResponse> handleMailServiceException(MailServiceException ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage(), "MAIL_SERVICE_ERROR");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgumentException(IllegalArgumentException ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage(), "INVALID_ARGUMENT");
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalStateException(IllegalStateException ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.BAD_REQUEST, ex.getMessage(), "INVALID_STATE");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccesDeniedException(AccessDeniedException ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.FORBIDDEN, ex.getMessage(), "ACCESS_DENIED");
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ErrorResponse> handleRuntimeException(RuntimeException ex) {
        log.error("RuntimeException encountered: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage(), "RUNTIME_EXCEPTION");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(Exception ex) {
        log.error("Error encountered: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.INTERNAL_SERVER_ERROR, ex.getMessage(), "EXCEPTION");
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public ResponseEntity<ErrorResponse> handleDataAccessException(DataAccessException ex) {
        log.error("Database error", ex);

        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong while processing your request",
                "DATABASE_ERROR"
        );
    }


    @ExceptionHandler(jakarta.persistence.PersistenceException.class)
    public ResponseEntity<ErrorResponse> handlePersistenceException(PersistenceException ex) {
        log.error("Persistence error", ex);

        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong while processing your request",
                "PERSISTENCE_ERROR"
        );
    }
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleInvalidJson(HttpMessageNotReadableException ex) {
        log.error("Malformed request body", ex);

        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Invalid request",
                "INVALID_JSON"
        );
    }

    @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {

        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Invalid parameter type provided",
                "INVALID_PARAMETER"
        );
    }

    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {

//        String message = ex.getConstraintViolations()
//                .stream()
//                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
//                .collect(Collectors.joining(", "));
        String message = ex.getLocalizedMessage();

        Pattern pattern = Pattern.compile("Key \\(.*\\)=(.*) already exists\\.");
        Matcher matcher = pattern.matcher(message);

        if (matcher.find()) {
            message = matcher.group(0);
        }
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Error occured when processing your request",
                "VALIDATION_ERROR"
        );
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException ex) {

        log.error("Database error", ex);

        return buildResponse(
                HttpStatus.CONFLICT,
                "Error occured when processing your request",
                "DUPLICATE_TRANSACTION"
        );
    }

    @ExceptionHandler(org.hibernate.exception.ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleHibernateConstraintViolation(
            org.hibernate.exception.ConstraintViolationException ex) {
        log.error("Constraint violation", ex);
        return buildResponse(HttpStatus.CONFLICT, "A record with these details already exists", "DUPLICATE_TRANSACTION");
    }

////    @ExceptionHandler(SQLException.class)
//    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String message, String errorCode) {
//        return buildResponse(
//                HttpStatus.CONFLICT,
//                "Error occured when processing your request",
//                "DUPLICATE_TRANSACTION"
//        );}

private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String message, String errorCode) {
    ErrorResponse error = ErrorResponse.builder()
            .timestamp(OffsetDateTime.now().toString())
            .status(status.value())
            .message(message)
            .errorCode(errorCode)
            .build();

    return ResponseEntity.status(status).body(error);
}

}
