package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Lightweight projection pairing a configured file name with the destination
 * local path of its owning {@code SourceLocation}.
 *
 * <p>Used by the batch file-move workflow in
 * {@code FileRenameService} to route each renamed staging file to the
 * {@code localPath} of the {@code FileConfig} that owns it, rather than dumping
 * every file into a single destination.
 *
 * <p>{@code fileName} is the stored base name (no date part); it is compared for
 * exact equality against a renamed staging file after the trailing date and
 * extension have been stripped.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class FileDestinationDTO {
    private String fileName;
    private String localPath;
}
