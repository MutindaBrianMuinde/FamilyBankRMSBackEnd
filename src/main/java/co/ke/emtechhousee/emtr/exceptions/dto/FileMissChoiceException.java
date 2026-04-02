package co.ke.emtechhousee.emtr.exceptions.dto;

import lombok.Getter;
import java.util.List;

@Getter
public class FileMissChoiceException extends RuntimeException {

    private final List<MissingFileInfo> missingFiles;

    public FileMissChoiceException(List<MissingFileInfo> missingFiles) {
        super(buildMessage(missingFiles));
        this.missingFiles = missingFiles;
    }

    public FileMissChoiceException(String fileName, Long glMaintenanceId, String glName) {
        this(List.of(new MissingFileInfo(fileName, glMaintenanceId, glName)));
    }

    private static String buildMessage(List<MissingFileInfo> missingFiles) {
        return missingFiles.size() + " required files are missing";
    }

    public record MissingFileInfo(String fileName, Long glMaintenanceId, String glName) {}

    public String getFileName() {
        return missingFiles.isEmpty() ? null : missingFiles.getFirst().fileName();
    }

    public Long getGlMaintenanceId() {
        return missingFiles.isEmpty() ? null : missingFiles.getFirst().glMaintenanceId();
    }

    public String getGlName() {
        return missingFiles.isEmpty() ? null : missingFiles.getFirst().glName();
    }
}