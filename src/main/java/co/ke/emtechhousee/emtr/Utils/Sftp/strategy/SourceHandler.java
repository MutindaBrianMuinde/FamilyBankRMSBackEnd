package co.ke.emtechhousee.emtr.Utils.Sftp.strategy;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;

import java.util.Date;
import java.util.List;

public interface SourceHandler {

    void process(SourceLocation location, FileConfig fileConfig, Date date, String sessionId) throws Exception;

    default boolean downloadFolder(SourceLocation location, String remoteFolder, String localFolder)
            throws Exception {
        return downloadFolder(location, remoteFolder, localFolder, null);
    }

    boolean downloadFolder(SourceLocation location, String remoteFolder, String localFolder,
                           String sessionId) throws Exception;

    boolean remotePathExists(SourceLocation location, String remotePath) throws Exception;

    List<String> findMatchingDirectories(SourceLocation location, String baseRemotePath,
                                         String dateSuffix) throws Exception;
}