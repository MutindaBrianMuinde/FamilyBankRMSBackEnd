package co.ke.emtechhousee.emtr.exceptions.dto;

import lombok.Builder;
import lombok.Getter;


@Builder
@Getter
public class ErrorResponse {
    private String timestamp;
    private int status;
    private String message;
    private String errorCode;

    public ErrorResponse() {
    }

    public ErrorResponse(String timestamp, int status, String message, String errorCode) {
        this.timestamp = timestamp;
        this.status = status;
        this.message = message;
        this.errorCode = errorCode;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public void setStatus(int status) {
        this.status = status;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    @Override
    public String toString() {
        return "ErrorResponse{" +
               "timestamp='" + timestamp + '\'' +
               ", status=" + status +
               ", message='" + message + '\'' +
               ", errorCode='" + errorCode + '\'' +
               '}';
    }
}
