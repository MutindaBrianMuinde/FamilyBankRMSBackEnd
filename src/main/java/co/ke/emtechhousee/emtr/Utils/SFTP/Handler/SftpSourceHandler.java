package co.ke.emtechhousee.emtr.Utils.SFTP.Handler;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SourceHandler;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import com.jcraft.jsch.*;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Vector;

@Service("SFTP")
public class SftpSourceHandler implements SourceHandler {

    @Override
    public void process(SourceLocation location, String fileName) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        try {
            JSch jsch = new JSch();
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(location.getPassword());
            session.setConfig("StrictHostKeyChecking", "no");
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            Path localDir = Paths.get(location.getLocalPath());
            Files.createDirectories(localDir);
            String localFilePath = localDir.resolve(fileName).toString();

            File localFile = new File(localFilePath);
            if (localFile.exists()) {
                throw new DuplicateKeyException("File already exists: " + localFilePath);
            }

            String remoteFilePath = location.getRemotePath() + File.separator + fileName;

            try (FileOutputStream fos = new FileOutputStream(localFilePath)) {
                channelSftp.get(remoteFilePath, fos);
            }
        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
    }

    @Override
    public boolean downloadFolder(SourceLocation location, String remoteFolder, String localFolder) throws Exception {
        Session session = null;
        ChannelSftp channelSftp = null;
        try {
            JSch jsch = new JSch();
            session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(location.getPassword());
            session.setConfig("StrictHostKeyChecking", "no");
            session.connect();

            channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            try {
                channelSftp.cd(remoteFolder);
            } catch (SftpException e) {
                return false;
            }

            Path localPath = Paths.get(localFolder);
            Files.createDirectories(localPath);

            @SuppressWarnings("unchecked")
            Vector<ChannelSftp.LsEntry> files = channelSftp.ls(remoteFolder);
            for (ChannelSftp.LsEntry entry : files) {
                String entryName = entry.getFilename();
                if (".".equals(entryName) || "..".equals(entryName)) continue;

                String remoteFilePath = remoteFolder + File.separator + entryName;
                String localFilePath = localFolder + File.separator + entryName;

                if (entry.getAttrs().isDir()) {
                    downloadFolder(location, remoteFilePath, localFilePath);
                } else {
                    File localFile = new File(localFilePath);
                    if (localFile.exists()) {
                        throw new DuplicateKeyException("File already exists: " + localFilePath);
                    }
                    try (FileOutputStream fos = new FileOutputStream(localFilePath)) {
                        channelSftp.get(remoteFilePath, fos);
                    }
                }
            }
        } finally {
            if (channelSftp != null) channelSftp.disconnect();
            if (session != null) session.disconnect();
        }
        return true;
    }
}