package co.ke.emtechhousee.emtr.Utils.SFTP.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SourceHandlerFactory;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SourceHandler;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Slf4j
public class SftpService {

    private final SourceHandlerFactory handlerFactory;

    public void processSourceLocation(SourceLocation location, Date date) {

        if(location.getSourceType() == null || location.getSourceType() != SourceType.SFTP) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Expected Source Type is SFTP",
                    "INVALID SOURCE TYPE");
        }

        validateSftpConfig(location);

        ReconFileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);
        String fileName = buildExpectedFileName(fileConfig, date);

        SourceHandler handler = handlerFactory.getHandler("SFTP");
        handler.process(location, fileName);

        log.info("Successfully downloaded SFTP File {}", fileName);


    }

    private void validateSftpConfig(SourceLocation src) {
        if (src.getHostname() == null || src.getUsername() == null ||
                src.getRemotePath() == null || src.getLocalPath() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Missing required SFTP fields",
                    "INVALID_SFTP_CONFIG");
        }
    }

    private void validateFileConfig(ReconFileConfig fileConfig) {
        if (fileConfig.getFileName() == null || fileConfig.getFileName().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "File Config disabled",
                    "FILE_CONFIG_DISABLED");
        }
    }

    private String buildExpectedFileName(ReconFileConfig fileConfig, Date date) {
        String ext = fileConfig.getFileExtension();
        if (!ext.startsWith(".")) {
            ext = "." + ext;
        }

        if (!fileConfig.getFileDateFormat().isEmpty() && fileConfig.getFileDateFormat() != null) {
            return fileConfig.getFileName() + new SimpleDateFormat(fileConfig.getFileDateFormat()).format(date).toUpperCase(Locale.ENGLISH) + ext;
        }
        return fileConfig.getFileName() + new SimpleDateFormat(fileConfig.getFileDateFormat()).format(date);
    }
}
