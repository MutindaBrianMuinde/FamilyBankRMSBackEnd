//package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions;
//
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.core.annotation.Order;
//import org.springframework.http.HttpStatus;
//import org.springframework.http.ResponseEntity;
//import org.springframework.web.bind.annotation.ExceptionHandler;
//import org.springframework.web.bind.annotation.RestControllerAdvice;
//
//import java.time.LocalDateTime;
//import java.util.HashMap;
//import java.util.Map;
//
//@Slf4j
//@Order(1)
//@RestControllerAdvice
//public class GFRExceptionHandler {
//
//    @ExceptionHandler(ProductConfigNotFoundException.class)
//    public ResponseEntity<Map<String, Object>> handleProductConfigNotFound(ProductConfigNotFoundException ex) {
//        log.error("ProductConfigNotFoundException: {}", ex.getMessage(), ex);
//
//        Map<String, Object> body = new HashMap<>();
//        body.put("timestamp", LocalDateTime.now().toString());
//        body.put("status", HttpStatus.NOT_FOUND.value());
//        body.put("error", "Product configuration not found");
//        body.put("message", ex.getMessage());
//
//        return new ResponseEntity<>(body, HttpStatus.NOT_FOUND);
//    }
//
//    @ExceptionHandler(DuplicateResourceException.class)
//    public ResponseEntity<Map<String, Object>> handleFileNotFound(DuplicateResourceException ex) {
//        log.error("Product configuration already exists: {}", ex.getMessage(), ex);
//
//        Map<String, Object> body = new HashMap<>();
//        body.put("timestamp", LocalDateTime.now().toString());
//        body.put("status", HttpStatus.CONFLICT.value());
//        body.put("error", "Config duplicate");
//        body.put("message", ex.getMessage());
//
//        return new ResponseEntity<>(body, HttpStatus.CONFLICT);
//    }
//
//    @ExceptionHandler(FileNotFoundException.class)
//    public ResponseEntity<Map<String, Object>> handleFileNotFound(FileNotFoundException ex) {
//        log.error("File Not found exception: {}", ex.getMessage(), ex);
//
//        Map<String, Object> body = new HashMap<>();
//        body.put("timestamp", LocalDateTime.now().toString());
//        body.put("status", HttpStatus.NOT_FOUND.value());
//        body.put("error", "File not found");
//        body.put("message", ex.getMessage());
//
//        return new ResponseEntity<>(body, HttpStatus.NOT_FOUND);
//    }
//
//    @ExceptionHandler(FileReaderException.class)
//    public ResponseEntity<Map<String, Object>> handleFileReaderException(FileReaderException ex) {
//        log.error("File Reader exception: {}", ex.getMessage(), ex);
//
//        Map<String, Object> body = new HashMap<>();
//        body.put("timestamp", LocalDateTime.now().toString());
//        body.put("status", HttpStatus.BAD_REQUEST.value());
//        body.put("error", "Not reader error");
//        body.put("message", ex.getMessage());
//
//        return new ResponseEntity<>(body, HttpStatus.BAD_REQUEST);
//    }
//
//    @ExceptionHandler(FileDateFormatException.class)
//    public ResponseEntity<Map<String, Object>> handleFileDateFormatExceptions(FileDateFormatException ex) {
//        log.error("File Reader exception: {}", ex.getMessage(), ex);
//
//        Map<String, Object> body = new HashMap<>();
//        body.put("timestamp", LocalDateTime.now().toString());
//        body.put("status", HttpStatus.BAD_REQUEST.value());
//        body.put("error", "File date format exception");
//        body.put("message", ex.getMessage());
//
//        return new ResponseEntity<>(body, HttpStatus.BAD_REQUEST);
//    }
//
//    @ExceptionHandler(RuntimeException.class)
//    public ResponseEntity<Map<String, Object>> handleRuntimeException(RuntimeException ex) {
//        log.error("RuntimeException in GFR: {}", ex.getMessage(), ex);
//
//        Map<String, Object> body = new HashMap<>();
//        body.put("timestamp", LocalDateTime.now().toString());
//        body.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
//        body.put("error", "Internal Server Error");
//        body.put("message", ex.getMessage());
//
//        return new ResponseEntity<>(body, HttpStatus.INTERNAL_SERVER_ERROR);
//    }
//
//}
