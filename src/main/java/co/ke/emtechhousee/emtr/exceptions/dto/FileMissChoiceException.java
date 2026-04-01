package co.ke.emtechhousee.emtr.exceptions.dto;

import lombok.Getter;

@Getter
public class FileMissChoiceException extends RuntimeException {
    private final String fileName;
    private final Long glMaintenanceId;
    private final String glName;

    public FileMissChoiceException(String fileName, Long glMaintenanceId, String glName) {
        super("File missing for GL '" + glName + "': " + fileName);
        this.fileName = fileName;
        this.glMaintenanceId = glMaintenanceId;
        this.glName = glName;
    }
}
