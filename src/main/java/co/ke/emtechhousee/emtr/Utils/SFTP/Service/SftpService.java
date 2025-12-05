package co.ke.emtechhousee.emtr.Utils.SFTP.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SourceHandler;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SourceHandlerFactory;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.jcraft.jsch.SftpException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class SftpService {

    private final SourceHandlerFactory handlerFactory;

    public void processSftpFiles(SourceLocation location, Date date) throws Exception {
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);

        String fileName = buildExpectedFileName(fileConfig, date);
        SourceHandler handler = handlerFactory.getHandler("SFTP");

        try {
            handler.process(location, fileName);
        } catch (SftpException e) {
            throw new ResourceNotFoundException("File not found: " + fileName);
        }
        log.info("Downloaded file: {}", fileName);
    }

    public void processSftpFolder(SourceLocation location, String dateStr) throws Exception {
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);
        Date date = parseDate(dateStr);


        String dateSuffix = new SimpleDateFormat(fileConfig.getFileDateFormat()).format(date);
        String remoteFolder = location.getRemotePath() + File.separator + dateSuffix;
        String localFolder = location.getLocalPath() + File.separator + dateSuffix;

        log.info("Remote: {}", remoteFolder);
        log.info("Local: {}", localFolder);

        if(location.getReconFileConfig() != null) {
            FileConfig currentFileConfig = location.getReconFileConfig();
            remoteFolder = location.getRemotePath() + File.separator + currentFileConfig.getFileName() + dateSuffix;
            localFolder = location.getLocalPath() + File.separator + currentFileConfig.getFileName() + dateSuffix;
        }

        File localDir = new File(localFolder);
        if (localDir.exists()) {
            throw new DuplicateKeyException("Folder already exists!!");
        }

        SourceHandler handler = handlerFactory.getHandler("SFTP");
        boolean exists = handler.downloadFolder(location, remoteFolder, localFolder);

        if (!exists) {
            throw new ResourceNotFoundException("Remote folder not found: " + remoteFolder);
        }

        log.info("Downloaded folder: {} → {}", remoteFolder, localFolder);
    }

    private void validateSourceType(SourceLocation location) {
        if (location.getSourceType() != SourceType.SFTP) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Expected SFTP", "INVALID_SOURCE_TYPE");
        }
    }

    private void validateSftpConfig(SourceLocation src) {
        if (src.getHostname() == null || src.getUsername() == null ||
                src.getRemotePath() == null || src.getLocalPath() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Missing SFTP config", "INVALID_SFTP_CONFIG");
        }
    }

    private void validateFileConfig(FileConfig config) {
        if (config == null || config.getFileName() == null || config.getFileName().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File config disabled", "FILE_CONFIG_DISABLED");
        }
    }


    private String buildExpectedFileName(FileConfig config, Date date) {
        String ext = config.getFileExtension();
        if (!ext.startsWith(".")) ext = "." + ext;

        if (config.getFileDateFormat() != null && !config.getFileDateFormat().isEmpty()) {
            return config.getFileName() +
                    new SimpleDateFormat(config.getFileDateFormat()).format(date).toUpperCase(Locale.ENGLISH) + ext;
        }
        return config.getFileName() + ext;
    }


    private Date parseDate(String dateStr) throws Exception {
        if (dateStr == null || dateStr.isEmpty()) return null;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        return sdf.parse(dateStr);
    }

}