package co.ke.emtechhousee.emtr.Utils.Sftp.handler;

import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Map;

@Getter
public class FileConflictException extends ApiException {

    private final transient Map<String, Object> details;

    public FileConflictException(String localPath, Map<String, Object> details) {
        super(HttpStatus.CONFLICT, "File already exists: " + localPath, "FILE_ALREADY_EXISTS");
        this.details = details;
    }
}
