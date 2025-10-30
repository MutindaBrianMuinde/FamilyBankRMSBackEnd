package co.ke.emtechhousee.emtr.Utils.SFTP;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagement;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagementService;
import com.jcraft.jsch.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class UgandaFileSFTPService {
    private final SFTPService sftpService;
    private final ReconFileManagementService reconFileManagementService;
    private final ReconFileRepository reconFileRepository;
    @Value("${sftp.host}")
    private String host;
    @Value("${sftp.port}")
    private int port;
    @Value("${sftp.username}")
    private String username;
    @Value("${sftp.password}")
    private String password;
    @Value("${sftp1.host}")
    private String host1;
    @Value("${sftp1.port}")
    private int port1;
    @Value("${sftp1.username}")
    private String username1;
    @Value("${sftp1.password}")
    private String password1;

    public static String formatSchoolPayReconDate(Date date, String datePattern) {
        SimpleDateFormat sdf = new SimpleDateFormat(datePattern);
        return sdf.format(date).toUpperCase();
    }



    public void download(ChannelSftp channelSftp, ReconFileConfig reconFileConfig) throws Exception {
        Date currentDate = new Date();

        Date fileDate = null;

        if(Objects.equals(reconFileConfig.getReconType(), "B2C_UGANDA_MTN") && Objects.equals(reconFileConfig.getFileType(), "THIRD_PARTY")){
            fileDate = new Date();
        } else if (Objects.equals(reconFileConfig.getReconType(), "C2B_UGANDA") && Objects.equals(reconFileConfig.getFileType(), "MTN THIRD PARTY")) {
            fileDate = new Date();
        }else if (Objects.equals(reconFileConfig.getReconType(), "MTN_REBALANCE") && Objects.equals(reconFileConfig.getFileType(), "ThirdParty")) {
            fileDate = new Date();
        }else if (Objects.equals(reconFileConfig.getReconType(), "MTN_REBALANCING") && Objects.equals(reconFileConfig.getFileType(), "ThirdParty")) {
            fileDate = new Date();
        }else if (Objects.equals(reconFileConfig.getReconType(), "SCHOOL_PAY") && Objects.equals(reconFileConfig.getFileType(), "MNO")) {
            fileDate = new Date();
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(currentDate);
            calendar.add(Calendar.DAY_OF_YEAR, -1);

            Date previousDate = calendar.getTime();
            String schoolPayThirdPartyModifiedName = reconFileConfig.getFileName();
            schoolPayThirdPartyModifiedName = schoolPayThirdPartyModifiedName + formatSchoolPayReconDate(previousDate, reconFileConfig.getFileDateFormat())+".to.";

            reconFileConfig.setFileName(schoolPayThirdPartyModifiedName);
        } else {
            // Create a Calendar instance and set it to the current date
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(currentDate);

            // Subtract one day from the current date
            calendar.add(Calendar.DAY_OF_YEAR, -1);

            // Get the new date (yesterday's date)
             fileDate = calendar.getTime();
        }


        AtomicReference<String> formattedATMReconDate = new AtomicReference<>(formatSchoolPayReconDate(fileDate, reconFileConfig.getFileDateFormat()));

        log.info("Formatted Recon Date {} ", formattedATMReconDate);

        AtomicReference<String> fileName = new AtomicReference<>(reconFileConfig.getFileName() + formattedATMReconDate + reconFileConfig.getFileExtension());

        if(!Objects.equals(reconFileConfig.getReconType(), "UG_MT950_NOSTRO_FOLDER")){
            fileName.set(reconFileConfig.getFileName() + formattedATMReconDate + reconFileConfig.getFileExtension());
        }

        log.info("File Name {} ", fileName.get());

        String remoteFilePath = "";
        ArrayList<String> remoteFilePaths = new ArrayList<>();
        String [] citiBankMTFolders = {"KE_MT940_NOSTRO_FOLDER", "RW_MT940_NOSTRO_FOLDER", "UG_MT940_NOSTRO_FOLDER", "DRC_MT940_NOSTRO_FOLDER", "TZ_MT940_NOSTRO_FOLDER", "TZ_MT950_NOSTRO_FOLDER"};

        if(Objects.equals(reconFileConfig.getReconType(), "UG_MT950_NOSTRO_FOLDER")){
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(currentDate);

            // Subtract one day from the current date
            calendar.add(Calendar.DAY_OF_YEAR, -1);

            // Get the new date (yesterday's date)
            fileDate = calendar.getTime();

            remoteFilePaths = sftpService.getFilePaths(reconFileConfig.getRemoteFilePath(),  formatSchoolPayReconDate(fileDate, reconFileRepository.findByReconType("SAMPLE_MT_FILE").getFileDateFormat()), channelSftp);
        } else if (Arrays.asList(citiBankMTFolders).contains(reconFileConfig.getReconType())) {
            fileDate = new Date();
            log.info("***** MT_940 FILE DATE ***** = {}", fileDate);
            remoteFilePaths = sftpService.getFilePaths(reconFileConfig.getRemoteFilePath(),  formatSchoolPayReconDate(fileDate, reconFileRepository.findByReconType("SAMPLE_MT_FILE").getFileDateFormat()), channelSftp);
        } else{
             remoteFilePath = sftpService.getFileName(reconFileConfig.getRemoteFilePath(), formattedATMReconDate.get(), reconFileConfig.getFileName(), channelSftp);
        }


       log.info("REMOTE FILE PATH: ++++++++++++++ {} ", remoteFilePath);



        log.info("**************************************************************************************************************** ");



        Path path = Paths.get(reconFileConfig.getLocalFilePath() + fileName.get());
        boolean exists = Files.exists(path);
        log.info("Local School Pay Path  {} ", reconFileConfig.getLocalFilePath() + fileName.get());

        log.info("File Path Exists {} ", exists);
        if (!exists) {
            ReconFileManagement fileManagement = new ReconFileManagement();
            fileManagement.setFileName(fileName.get());
            fileManagement.setFileType(reconFileConfig.getFileType());
            fileManagement.setFileDate(fileDate);
            fileManagement.setReconType(reconFileConfig.getReconType());
            fileManagement.setRemoteFilePath(remoteFilePath);
            fileManagement.setLocalFilePath(reconFileConfig.getLocalFilePath() + fileName.get());

            try {
                boolean isDownloaded;
                if(Objects.equals(reconFileConfig.getReconType(), "UG_MT950_NOSTRO_FOLDER") || Arrays.asList(citiBankMTFolders).contains(reconFileConfig.getReconType())){
                    for (String filePath: remoteFilePaths){
                        String[] pathElements = filePath.split("/");

                        fileName.set(pathElements[pathElements.length - 1]);

                        isDownloaded = sftpService.downloadFileFromODIServer(filePath, reconFileConfig.getLocalFilePath() + reconFileConfig.getFileName() + "/" + reconFileConfig.getFileName() + "_" + formattedATMReconDate + "/" + fileName.get(), channelSftp);

                        fileManagement.setFileLoaded(isDownloaded);

                        reconFileManagementService.keepFileRecord(fileManagement);
                    }
                }else{
                    isDownloaded = sftpService.downloadFileFromODIServer(remoteFilePath, reconFileConfig.getLocalFilePath() + fileName.get(), channelSftp);

                    fileManagement.setFileLoaded(isDownloaded);

                    reconFileManagementService.keepFileRecord(fileManagement);
                }

            } catch (SftpException | IOException | JSchException e) {
                log.info("JSCH | SFTP | IO ERROR MESSAGE: {} ", e.getMessage());
                throw new RuntimeException(e);
            }
        }
    }



    @Scheduled(cron = "${files.cron.first}")
    public void execute() throws Exception {
        log.info("***************** Attempting to download recon files *****************");
        Session session = sftpService.createSession(username, host, port, password);;
        ChannelSftp channelSftp = sftpService.setupSftpChannel(session);
        List<ReconFileConfig> fileProperties = this.reconFileRepository.findAll();
        fileProperties.forEach(reconFileConfig -> {
            try {
                download(channelSftp, reconFileConfig);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
//                throw new RuntimeException(e);
            }
        });

        channelSftp.disconnect();
        session.disconnect();

        Session session1 = sftpService.createSession(username1, host1, port1, password1);
        ChannelSftp channelSftp1 = sftpService.setupSftpChannel(session1);

        List<ReconFileConfig> sessionTwoConfigs = reconFileRepository.fetchAllByReconType();
        sessionTwoConfigs.forEach(config -> {
            try {
                download(channelSftp1, config);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
                throw new RuntimeException(e);
            }
        });

        channelSftp1.disconnect();
        session1.disconnect();

        log.info("***************** Finished attempting to download recon files *****************");
    }

    @Scheduled(cron = "${files.cron.second}")
    public void executeTwo() throws Exception {
        log.info("***************** Attempting to download recon files *****************");
        Session session = sftpService.createSession(username, host, port, password);
        ChannelSftp channelSftp = sftpService.setupSftpChannel(session);
        List<ReconFileConfig> fileProperties = this.reconFileRepository.findAll();
        fileProperties.forEach(reconFileConfig -> {
            try {
               download(channelSftp, reconFileConfig);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
            }
        });

        channelSftp.disconnect();
        session.disconnect();

        Session session1 = sftpService.createSession(username1, host1, port1, password1);
        ChannelSftp channelSftp1 = sftpService.setupSftpChannel(session1);

        List<ReconFileConfig> sessionTwoConfigs = reconFileRepository.fetchAllByReconType();
        sessionTwoConfigs.forEach(config -> {
            try {
                download(channelSftp1, config);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
                throw new RuntimeException(e);
            }
        });
        channelSftp1.disconnect();
        session1.disconnect();
        log.info("***************** Finished attempting to download recon files *****************");
    }

    @Scheduled(cron = "${files.cron.third}")
    public void executeThree() throws Exception {
        log.info("***************** Attempting to download recon files *****************");
        Session session = sftpService.createSession(username, host, port, password);
        ChannelSftp channelSftp = sftpService.setupSftpChannel(session);
        List<ReconFileConfig> fileProperties = this.reconFileRepository.findAll();
        fileProperties.forEach(reconFileConfig -> {
            try {
                download(channelSftp, reconFileConfig);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
//                throw new RuntimeException(e);
            }
        });
        channelSftp.disconnect();
        session.disconnect();

        Session session1 = sftpService.createSession(username1, host1, port1, password1);
        ChannelSftp channelSftp1 = sftpService.setupSftpChannel(session1);

        List<ReconFileConfig> sessionTwoConfigs = reconFileRepository.fetchAllByReconType();
        sessionTwoConfigs.forEach(config -> {
            try {
                download(channelSftp1, config);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
                throw new RuntimeException(e);
            }
        });

        channelSftp1.disconnect();
        session1.disconnect();
        log.info("***************** Finished attempting to download recon files *****************");
    }

    @Scheduled(cron = "${files.cron.fourth}")
    public void executeFour() throws Exception {
        log.info("***************** Attempting to download recon files *****************");
        Session session = sftpService.createSession(username, host, port, password);
        ChannelSftp channelSftp = sftpService.setupSftpChannel(session);
        List<ReconFileConfig> fileProperties = this.reconFileRepository.findAll();
        fileProperties.forEach(reconFileConfig -> {
            try {
                download(channelSftp, reconFileConfig);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
                throw new RuntimeException(e);
            }
        });
        channelSftp.disconnect();
        session.disconnect();

        Session session1 = sftpService.createSession(username1, host1, port1, password1);
        ChannelSftp channelSftp1 = sftpService.setupSftpChannel(session1);


        List<ReconFileConfig> sessionTwoConfigs = reconFileRepository.fetchAllByReconType();
        sessionTwoConfigs.forEach(config -> {
            try {
                download(channelSftp1, config);
            } catch (Exception e) {
                log.info("Error Downloading File: {}", e.getMessage());
                throw new RuntimeException(e);
            }
        });


        channelSftp1.disconnect();
        session1.disconnect();
        log.info("***************** Finished attempting to download recon files *****************");
    }
}
