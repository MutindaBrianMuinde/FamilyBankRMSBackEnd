package co.ke.emtechhousee.emtr.Utils.SFTP.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SftpFolderDownloadRequest;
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

    public void processSftpFiles(SourceLocation location, Date date, String fileType) throws Exception {
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);
        validateFileType(fileConfig, fileType);

        String fileName = buildExpectedFileName(fileConfig, date);
        SourceHandler handler = handlerFactory.getHandler("SFTP");

        try {
            handler.process(location, fileName);
        } catch (SftpException e) {
            throw new ResourceNotFoundException("File not found: " + fileName);
        }
        log.info("Downloaded file: {}", fileName);
    }

    public void processSftpFolder(SourceLocation location, SftpFolderDownloadRequest request) throws Exception {
        validateSourceType(location);
        validateSftpConfig(location);

        FileConfig fileConfig = location.getReconFileConfig();
        validateFileConfig(fileConfig);
        validateFileType(fileConfig, request.getFileType());

        Date date = parseDate(request.getDateStr());

        String monthFolder = null;
        if (request.isIncludeMonth() && request.getMonthFormat() != null && date != null) {
            monthFolder = formatDate(date, request.getMonthFormat());
        }

        String dateFolder = null;
        if (request.isIncludeDateFolder() && fileConfig.getFileDateFormat() != null && date != null) {
            dateFolder = formatDate(date, fileConfig.getFileDateFormat());
        }

        String remoteFolder = buildDynamicPath(location.getRemotePath(), request.getFolderOrder(), monthFolder, request.getPredefinedFolder(), dateFolder);
        String localFolder = buildDynamicPath(location.getLocalPath(), request.getFolderOrder(), monthFolder, request.getPredefinedFolder(), dateFolder);

        log.info("Remote: {}", remoteFolder);
        log.info("Local: {}", localFolder);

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

    private void validateFileType(FileConfig config, String requested) {
        if (requested == null || requested.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File type required", "FILE_TYPE_MISSING");
        }

        try {
            FileConfig.FileType requestedType = FileConfig.FileType.valueOf(requested.toUpperCase());
            if (config.getFileType() != requestedType) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "File type mismatch! Expected: " + config.getFileType() + ", got: " + requestedType,
                        "FILE_TYPE_MISMATCH");
            }
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Invalid file type: " + requested,
                    "INVALID_FILE_TYPE");
        }
    }


    private String buildExpectedFileName(FileConfig config, Date date) {
        String ext = String.valueOf(config.getFileExtension());
        if (!ext.startsWith(".")) ext = "." + ext;

        if (config.getFileDateFormat() != null && !config.getFileDateFormat().isEmpty()) {
            return config.getFileName() +
                    new SimpleDateFormat(config.getFileDateFormat()).format(date).toUpperCase(Locale.ENGLISH) + ext;
        }
        return config.getFileName() + ext;
    }

    private String buildDynamicPath(String base, List<String> order,
                                    String month, String predefined, String dateFolder) {
        StringBuilder path = new StringBuilder(base);
        List<String> parts = order != null && !order.isEmpty() ? order : Arrays.asList("month", "predefined", "date");

        for (String part : parts) {
            switch (part.toLowerCase()) {
                case "month" -> { if (month != null) path.append(File.separator).append(month); }
                case "predefined" -> { if (predefined != null && !predefined.isEmpty()) path.append(File.separator).append(predefined); }
                case "date" -> { if (dateFolder != null) path.append(File.separator).append(dateFolder); }
            }
        }
        return path.toString();
    }

    private Date parseDate(String dateStr) throws Exception {
        if (dateStr == null || dateStr.isEmpty()) return null;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        return sdf.parse(dateStr);
    }

    private String formatDate(Date date, String pattern) {
        return new SimpleDateFormat(pattern, Locale.ENGLISH).format(date).toUpperCase(Locale.ENGLISH);
    }

    public boolean downloadByExactPath(SourceLocation loc, String remote, String local, SftpFolderDownloadRequest req) {
        try {
            new File(local).mkdirs();
            return handlerFactory.getHandler("SFTP").downloadFolder(loc, remote, local);
        } catch (Exception e) {
            log.error("Download failed: {}", e.getMessage());
            return false;
        }
    }
}