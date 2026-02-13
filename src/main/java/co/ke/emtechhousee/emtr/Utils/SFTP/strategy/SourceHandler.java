package co.ke.emtechhousee.emtr.Utils.SFTP.strategy;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;

import java.util.List;

public interface SourceHandler {
    void process(SourceLocation location, String fileName) throws Exception;

    default boolean downloadFolder(SourceLocation location, String remoteFolder, String localFolder)
            throws Exception {
        return downloadFolder(location, remoteFolder, localFolder, null);
    }

    boolean downloadFolder(SourceLocation location, String remoteFolder, String localFolder, String sessionId) throws Exception;

    List<String> findMatchingDirectories(SourceLocation location, String baseRemotePath, String dateSuffix) throws Exception;
}