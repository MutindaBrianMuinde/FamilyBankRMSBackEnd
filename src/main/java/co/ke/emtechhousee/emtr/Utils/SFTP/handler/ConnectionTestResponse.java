package co.ke.emtechhousee.emtr.Utils.SFTP.handler;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConnectionTestResponse {

    private boolean success;
    private String message;
    private String hostname;
    private Integer port;
    private String username;
    private Boolean remotePathAccessible;
    private String errorType;
    private String errorCode;

    @Builder.Default
    private LocalDateTime timestamp = LocalDateTime.now();

    public static ConnectionTestResponse success(String hostname, Integer port,
                                                 String username, boolean pathAccessible,
                                                 String remotePath) {
        String message = "SFTP connection established successfully.";
        if (pathAccessible) {
            message += " Remote path is accessible: " + remotePath;
        } else {
            message += " Connected but remote path may not exist: " + remotePath;
        }

        return ConnectionTestResponse.builder()
                .success(true)
                .message(message)
                .hostname(hostname)
                .port(port)
                .username(username)
                .remotePathAccessible(pathAccessible)
                .build();
    }

    public static ConnectionTestResponse failure(String errorMessage, String errorType, String errorCode) {
        return ConnectionTestResponse.builder()
                .success(false)
                .message(errorMessage)
                .errorType(errorType)
                .errorCode(errorCode)
                .build();
    }

    public static ConnectionTestResponse failure(String errorMessage, String errorType) {
        return failure(errorMessage, errorType, null);
    }
}