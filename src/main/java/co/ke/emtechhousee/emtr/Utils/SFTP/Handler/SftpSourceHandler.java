package co.ke.emtechhousee.emtr.Utils.SFTP.Handler;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SourceHandler;
import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Service("SFTP")
public class SftpSourceHandler implements SourceHandler {

    @Override
    public void process(SourceLocation location, String fileName) {
        try {
            JSch jsch = new JSch();

            Session session = jsch.getSession(location.getUsername(), location.getHostname(), location.getPort());
            session.setPassword(location.getPassword());

            java.util.Properties config = new java.util.Properties();
            config.put("StrictHostKeyChecking", "no");
            session.setConfig(config);
            session.connect();

            ChannelSftp channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            Path localDir = Paths.get(location.getLocalPath());
            Files.createDirectories(localDir);
            String localFilePath = localDir.resolve(fileName).toString();

            String remoteFilePath = location.getRemotePath()+ File.separator + fileName;

            try (FileOutputStream fos = new FileOutputStream(localFilePath)) {
                channelSftp.get(remoteFilePath, fos);
            }
            channelSftp.disconnect();
            session.disconnect();
        } catch (Exception e) {
            throw new RuntimeException("SFTP Download Failed! " + e.getMessage(), e);
        }
    }

}
