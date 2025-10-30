package co.ke.emtechhousee.emtr.Utils.SFTP;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.Data.Http.Response.DownloadFileResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagement;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagementRepo;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagementService;
import com.jcraft.jsch.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class SFTPService {
    private final ReconFileManagementService reconFileManagementService;
    private final ReconFileManagementRepo reconFileManagementRepo;
    private final RoleConfigRepository roleConfigRepository;
    private final MailService mailService;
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
    @Value("${sftp.remote-file-path-atm}")
    private String remoteDirectoryPathAtmKenya;
    @Value("${sftp.remote-file-path-atm-uganda}")
    private String remoteDirectoryPathAtmUganda;
    @Value("${sftp.remote-file-path-atm-tz}")
    private String remoteDirectoryPathAtmTz;
    @Value("${sftp.remote-file-path-atm-ss}")
    private String remoteDirectoryPathAtmSs;
    @Value("${sftp.remote-file-path-atm-rw}")
    private String remoteDirectoryPathAtmRw;
    @Value("${sftp.remote-file-path-atm-drc}")
    private String remoteDirectoryPathAtmDrc;
    @Value("${sftp.remote-file-path-equitel}")
    private String remoteDirectoryPathEquitel;
    @Value("${spring.application.files.airtime}")
    private String equitelAirtimePath;
    @Value("${spring.application.files.atm}")
    private String atmFilePath;
    private final ReconFileRepository reconFileRepository;

    public static Date getReconDate(Date date) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        calendar.add(Calendar.DAY_OF_MONTH, 1);
        return calendar.getTime();
    }

    public static String formatATMReconDate(Date date) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd");
        return sdf.format(date);
    }

    public static String formatEquitelAirtimeReconDate(Date date) {
//        SimpleDateFormat inputFormatter = new SimpleDateFormat("dd-MMM-yyyy");
        SimpleDateFormat sdf = new SimpleDateFormat("dd-MMM-yyyy");
        return sdf.format(date).toUpperCase();
    }

    private boolean isRemoteHostReachable() {
        try {
            InetAddress remoteAddress = InetAddress.getByName(host);
            return remoteAddress.isReachable(5000);
        } catch (Exception e) {
            return false;
        }
    }

    public boolean downloadFileFromODIServer(String remoteDirectoryPath, String localFilePath, ChannelSftp channelSftp) throws SftpException, IOException, JSchException {
        log.info("*************************************INSIDE DOWNLOAD FROM ODI SERVER **************************************************");
        AtomicBoolean res = new AtomicBoolean();

        log.info("Remote File Path {} ", remoteDirectoryPath);

        localFilePath = localFilePath;

        log.info("Local File Directory {} ", localFilePath);


        try {
//            JSch jsch = new JSch();
//            Session session = jsch.getSession(username, host, port);
//            session.setPassword(password);
//
//            // Avoid strict host key checking
//            Properties config = new Properties();
//            config.put("StrictHostKeyChecking", "no");
//            session.setConfig(config);
//
//            session.connect();
//
//            ChannelSftp channelSftp = (ChannelSftp) session.openChannel("sftp");
//            channelSftp.connect();

            // Check if the file exists on the remote server
            SftpATTRS attrs = channelSftp.stat(remoteDirectoryPath);

            String landingDirectory = channelSftp.pwd();
            System.out.println("Landing Directory: " + landingDirectory);

            if (attrs != null) {
                // Download the file
                File localFile = new File(localFilePath);
                try (FileOutputStream fos = new FileOutputStream(localFile);
                     InputStream is = channelSftp.get(remoteDirectoryPath)) {
                    byte[] buffer = new byte[1024];
                    int readBytes;
                    while ((readBytes = is.read(buffer)) != -1) {
                        fos.write(buffer, 0, readBytes);
                    }
                }

                log.info("*************************************FILE DOWNLOADED **************************************************");

                res.set(true);
            } else {
                log.info("*************************************FILE NOT DOWNLOADED **************************************************");
                res.set(false);
            }


//            channelSftp.disconnect();
//            session.disconnect();
        } catch (Exception e) {

            if (Objects.equals(e.getMessage(), "No such file")) {
                log.error("SFTP ERROR MESSAGE: {}", e.getMessage());
            } else if (Objects.equals(e.getMessage(), "java.net.SocketException: Network is unreachable")) {
                log.error("SFTP ERROR MESSAGE {} ", e.getMessage());
                roleConfigRepository.getAllAdmins().forEach(adminEmail -> {
                    try {
                        mailService.sendEmail(adminEmail,
                                "The Host " + host + " is unreachable from Reconmaster. Reconcilliation files cannot be downloaded",
                                "Host" + host + "(ODI Server) " + "is unreachable from recon master" + "\n"
                        );
                    } catch (Exception err) {
                        System.out.println(err.getMessage());
                    }

                });
            } else if (Objects.equals(e.getMessage(), "java.net.ConnectException: Connection timed out")) {
                roleConfigRepository.getAllAdmins().forEach(adminEmail -> {
                    try {
                        mailService.sendEmail(adminEmail,
                                "The Host " + host + " is unreachable from Reconmaster. Reconcilliation files cannot be downloaded",
                                "Host" + host + "(ODI Server) " + "is unreachable from recon master" + "\n"
                        );
                    } catch (Exception err) {
                        System.out.println(err.getMessage());
                    }

                });
                log.error("SFTP ERROR MESSAGE {} ", e.getMessage());
            } else {
                log.error("SFTP ERROR MESSAGE: {}", e.getMessage());
//                e.printStackTrace();
            }
        }
        return res.get();
    }

    public boolean downloadFolderFromODIServer(Session session, String folderName, String remotePath, String localPath) throws JSchException, SftpException {
        ChannelSftp channelSftp = (ChannelSftp) session.openChannel("sftp");

        channelSftp.connect(); if (!doesRemoteFolderExist(channelSftp, remotePath)) {
            System.out.println("Remote folder does not exist: " + remotePath);
            channelSftp.disconnect();
            return false;
        }


        channelSftp.cd(remotePath);

        File localDir = new File(localPath + folderName);
        if (!localDir.exists()) {
            localDir.mkdirs();
        }

        Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(".");
        for (ChannelSftp.LsEntry entry : entries) {
            String filename = entry.getFilename();
            if (!filename.equals(".") && !filename.equals("..")) {
                if (entry.getAttrs().isDir()) {
                    downloadFolderFromODIServer(session, entry.getFilename(), remotePath + "/" + filename, localPath + "/" + filename);
                } else {
                    downloadFile(channelSftp, filename, localPath);
                }
            }
        }

        channelSftp.disconnect();
        session.disconnect();

        return true;
    }
    public void downloadFile(ChannelSftp channelSftp, String remoteFile, String localPath) throws SftpException {
        String localFilePath = localPath + "/" + remoteFile;

        channelSftp.get(remoteFile, localFilePath);
    }



    public void downloadATMFiles(String countryFile, String remoteDirectoryPathAtm, ChannelSftp channelSftp) {
        Date currentDate = new Date();

        // Create a Calendar instance and set it to the current date
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(currentDate);

        // Subtract one day from the current date
        calendar.add(Calendar.DAY_OF_YEAR, -1);

        // Get the new date (yesterday's date)
        Date yesterdayDate = calendar.getTime();

        AtomicReference<String> formattedATMReconDate = new AtomicReference<>(formatATMReconDate(yesterdayDate));

        log.info("Formatted ATM Date {} ", formattedATMReconDate);

        AtomicReference<String> fileName = new AtomicReference<>(countryFile + "." + formattedATMReconDate + ".csv");

        log.info("ATM FILE NAME {} ", fileName.get());

        log.info("**************************************************************************************************************** ");

        Path path = Paths.get(atmFilePath + fileName.get());
        boolean exists = Files.exists(path);
        log.info("LOCAL FILE PATH {} ", atmFilePath + fileName.get());
        log.info("FILE PATH {} ", path);
        log.info("FILE PATH EXISTS {} ", exists);
        if (!exists) {
            try {
                boolean isDownloaded = downloadFileFromODIServer(remoteDirectoryPathAtm + fileName.get(), atmFilePath+fileName.get(), channelSftp);
                ReconFileManagement fileManagement = new ReconFileManagement();
                fileManagement.setFileName(fileName.get());
                fileManagement.setFileType("FINACLE");
                fileManagement.setFileDate(yesterdayDate);
                fileManagement.setReconType("ATM_RECON");
                fileManagement.setLocalFilePath(atmFilePath+fileName.get());
                fileManagement.setRemoteFilePath(remoteDirectoryPathAtm + fileName.get());
                if (!isDownloaded) {
                    switch (countryFile) {
                        case "FFile", "FFile_TZ", "FFileDRC", "FFileRW", "FFileUG", "FFileSS" ->
                                fileManagement.setFileLoaded(false);
                    }
                } else {
                    fileManagement.setFileLoaded(true);
                }

                reconFileManagementService.keepFileRecord(fileManagement);

            } catch (SftpException | IOException | JSchException e) {
                log.info("JSCH | SFTP | IO ERROR MESSAGE: {} ", e.getMessage());
//                e.printStackTrace();
                throw new RuntimeException(e);
            }
        }
    }


    public void downloadEquitelAirtimeFile(String fileType, ChannelSftp channelSftp) {
//        equitelNewReconDate = airtimeReconDate;
        Date currentDate = new Date();

        // Create a Calendar instance and set it to the current date
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(currentDate);

        // Subtract one day from the current date
        calendar.add(Calendar.DAY_OF_YEAR, -1);

        // Get the new date (yesterday's date)
        Date yesterdayDate = calendar.getTime();

        AtomicReference<String> formattedAirtimeReconDate = new AtomicReference<>(formatEquitelAirtimeReconDate(yesterdayDate));

        log.info("Formatted Equitel Date {} ", formattedAirtimeReconDate.get().toUpperCase());

        AtomicReference<String> fileName = new AtomicReference<>(fileType + "." + formattedAirtimeReconDate.get().toUpperCase() + ".csv");

        log.info("AIRTIME FILE NAME {} ", fileName.get());

        log.info("**************************************************************************************************************** ");
        log.info("AIRTIME NEW FILE NAME {} ", fileName.get());

        Path path = Paths.get(equitelAirtimePath + fileName.get());
        boolean exists = Files.exists(path);
        log.info("LOCAL FILE PATH {} ", equitelAirtimePath + fileName.get());
        log.info("FILE PATH {} ", path);
        log.info("FILE PATH EXISTS {} ", exists);

        if (!exists) {
            try {
                boolean isDownloaded = downloadFileFromODIServer(remoteDirectoryPathEquitel + fileName.get(), equitelAirtimePath +fileName.get(), channelSftp);
                ReconFileManagement fileManagement = new ReconFileManagement();
                fileManagement.setFileName(fileName.get());
                fileManagement.setFileDate(yesterdayDate);
                fileManagement.setReconType("AIRTIME_RECON");
                fileManagement.setLocalFilePath(equitelAirtimePath+fileName.get());
                fileManagement.setRemoteFilePath(remoteDirectoryPathEquitel+fileName.get());

                switch (fileType) {
                    case "FinserveAirtime" -> {
                        fileManagement.setFileType("FINSERVE");
                    }
                    case "Fin_Finserve_Airtime" -> {
                        fileManagement.setFileType("FINACLE");
                    }
                }

                if (!isDownloaded) {
                    switch (fileType) {
                        case "FinserveAirtime" -> {
                            fileManagement.setFileType("FINSERVE");
                            fileManagement.setFileLoaded(false);
                        }
                        case "Fin_Finserve_Airtime" -> {
                            fileManagement.setFileType("FINACLE");
                            fileManagement.setFileLoaded(false);

                        }
                    }
                } else {
                    fileManagement.setFileLoaded(true);
                }

                reconFileManagementService.keepFileRecord(fileManagement);

            } catch (SftpException | IOException | JSchException e) {
                log.info("JSCH | SFTP | IO ERROR MESSAGE: {} ", e.getMessage());
                throw new RuntimeException(e);
            }
        }
    }

    public DownloadFileResponse manuallyDownloadFile(ReconFileManagement request) throws JSchException {
        JSch jsch = new JSch();
        Session session;

        if(Objects.equals(request.getReconType(), "MPESA_PAYBILL") || Objects.equals(request.getReconType(), "B2C_KENYA")
                || Objects.equals(request.getReconType(), "KENYA_MKESHO") || Objects.equals(request.getReconType(), "SUPER_AGENCY")){
           session = jsch.getSession(username1, host1, port1);
            session.setPassword(password1);
        }else{
            session = jsch.getSession(username, host, port);
            session.setPassword(password);
        }

        // Avoid strict host key checking
        Properties config = new Properties();
        config.put("StrictHostKeyChecking", "no");
        session.setConfig(config);

        session.connect();

        ChannelSftp channelSftp = (ChannelSftp) session.openChannel("sftp");
        channelSftp.connect();

        String localFilePath = getLocalFilePath(request);

        AtomicReference<DownloadFileResponse> response = new AtomicReference<>();
        reconFileManagementRepo.findByFileName(request.getFileName()).ifPresent(myFile -> {
            AtomicReference<ReconFileManagement> fileManagement = new AtomicReference<>(myFile);
            Path path = Paths.get(localFilePath + request.getFileName());
            boolean exists = Files.exists(path);
            if (!exists) {
                boolean isDownloaded = false;
                try {

                    if(request.getRemoteFilePath() == null || request.getRemoteFilePath().isEmpty()){
                        ReconFileConfig reconFileConfig = reconFileRepository.findReconFileConfigByFileNameAndReconType(request.getFileName(), request.getReconType()).get();

                        String remoteFilePath = getFileName(reconFileConfig.getRemoteFilePath(),formatReconDate(request.getFileDate(), reconFileConfig.getFileDateFormat()), reconFileConfig.getFileName(), channelSftp);

                        isDownloaded = downloadFileFromODIServer(remoteFilePath, request.getLocalFilePath(), channelSftp);
                    }else {
                        isDownloaded = downloadFileFromODIServer(request.getRemoteFilePath(), request.getLocalFilePath(), channelSftp);
                    }


                    if (!isDownloaded) {
                        fileManagement.get().setFileLoaded(false);
                        response.set(DownloadFileResponse.builder().statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value()).message("File " + request.getFileName() +  " not found").build());
                    } else {
                        fileManagement.get().setFileLoaded(true);
                        response.set(DownloadFileResponse.builder().statusCode(HttpStatus.OK.value()).message("File downloaded successfully").build());
                    }

                    fileManagement.set(reconFileManagementRepo.save(fileManagement.get()));

                } catch (SftpException | IOException | JSchException e) {
                    log.info("JSCH | SFTP | IO ERROR MESSAGE: {} ", e.getMessage());
                    response.set(DownloadFileResponse.builder().statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value()).message(e.getMessage()).build());
//                    e.printStackTrace();
                    throw new RuntimeException(e);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        });

        return response.get();
    }


    public List<DownloadFileResponse> batchFileDownload(List<ReconFileManagement> files){
        AtomicReference<List<DownloadFileResponse>> response = new AtomicReference<>();
        AtomicReference<DownloadFileResponse> res = new AtomicReference<>();
        List<DownloadFileResponse> myResponses = new ArrayList<>();
        files.forEach(file -> {
            try {
                res.set(manuallyDownloadFile(file));

                myResponses.add(res.get());
            } catch (JSchException e) {
                throw new RuntimeException(e);
            }
        });

        response.set(myResponses);

        return response.get();
    }


    public String getLocalFilePath(ReconFileManagement reconFileManagement) {
        String filePath = "";
        switch (reconFileManagement.getReconType()) {
            case "ATM_RECON" -> {
                filePath = atmFilePath;
            }
            case "AIRTIME_RECON" -> {
                filePath = equitelAirtimePath;
            }
        }

        return filePath;
    }

    public String getRemoteFilePath(ReconFileManagement reconFileManagement) {
        String filePath = "";

        if (reconFileManagement.getFileName().startsWith("FFile")) {
            filePath = remoteDirectoryPathAtmKenya;
        } else if (reconFileManagement.getFileName().startsWith("FFile_TZ")) {
            filePath = remoteDirectoryPathAtmTz;
        } else if (reconFileManagement.getFileName().startsWith("FFileDRC")) {
            filePath = remoteDirectoryPathAtmDrc;
        } else if (reconFileManagement.getFileName().startsWith("FFileRW")) {
            filePath = remoteDirectoryPathAtmRw;
        } else if (reconFileManagement.getFileName().startsWith("FFileSS")) {
            filePath = remoteDirectoryPathAtmSs;
        } else {
            filePath = remoteDirectoryPathAtmUganda;
        }
        return filePath;
    }

    public ReconFileManagement getLastRecord(ReconFileManagement reconFileManagement) {
        log.info("RECON FILE MANAGEMENT");
        return reconFileManagement;
    }


    @Scheduled(cron = "${files.cron.first}")
    public void execute() throws Exception {
        Session session = createSession(username, host, port, password);
        ChannelSftp channelSftp = setupSftpChannel(session);

        log.info("***************** Attempting to download ATM files *****************");
        downloadATMFiles("FFile", remoteDirectoryPathAtmKenya, channelSftp);
        downloadATMFiles("FFile_TZ", remoteDirectoryPathAtmTz, channelSftp);
        downloadATMFiles("FFileDRC", remoteDirectoryPathAtmDrc, channelSftp);
        downloadATMFiles("FFileRW", remoteDirectoryPathAtmRw, channelSftp);
        downloadATMFiles("FFileSS", remoteDirectoryPathAtmSs, channelSftp);
        downloadATMFiles("FFileUG", remoteDirectoryPathAtmUganda, channelSftp);
        log.info("***************** Finished attempting to download ATM files *****************");


        log.info("***************** Attempting to download ATM Equitel files *****************");
        downloadEquitelAirtimeFile("FinserveAirtime", channelSftp);
        downloadEquitelAirtimeFile("Fin_Finserve_Airtime", channelSftp);
        log.info("***************** Attempting to download Equitel files *****************");

        channelSftp.disconnect();
        session.disconnect();
    }

    @Scheduled(cron = "${files.cron.second}")
    public void executeTwo() throws Exception {
       Session session = createSession(username, host, port, password);
        ChannelSftp channelSftp = setupSftpChannel(session);

        log.info("***************** Attempting to download ATM files *****************");
        downloadATMFiles("FFile", remoteDirectoryPathAtmKenya, channelSftp);
        downloadATMFiles("FFile_TZ", remoteDirectoryPathAtmTz, channelSftp);
        downloadATMFiles("FFileDRC", remoteDirectoryPathAtmDrc, channelSftp);
        downloadATMFiles("FFileRW", remoteDirectoryPathAtmRw, channelSftp);
        downloadATMFiles("FFileSS", remoteDirectoryPathAtmSs, channelSftp);
        downloadATMFiles("FFileUG", remoteDirectoryPathAtmUganda, channelSftp);
        log.info("***************** Finished attempting to download ATM files *****************");


        log.info("***************** Attempting to download ATM Equitel files *****************");
        downloadEquitelAirtimeFile("FinserveAirtime", channelSftp);
        downloadEquitelAirtimeFile("Fin_Finserve_Airtime", channelSftp);
        log.info("***************** Attempting to download Equitel files *****************");

        channelSftp.disconnect();
        session.disconnect();

    }


    @Scheduled(cron = "${files.cron.third}")
    public void executeThree() throws Exception {
        Session session = createSession(username, host, port, password);
        ChannelSftp channelSftp = setupSftpChannel(session);

        log.info("***************** Attempting to download ATM files *****************");
        downloadATMFiles("FFile", remoteDirectoryPathAtmKenya, channelSftp);
        downloadATMFiles("FFile_TZ", remoteDirectoryPathAtmTz, channelSftp);
        downloadATMFiles("FFileDRC", remoteDirectoryPathAtmDrc, channelSftp);
        downloadATMFiles("FFileRW", remoteDirectoryPathAtmRw, channelSftp);
        downloadATMFiles("FFileSS", remoteDirectoryPathAtmSs, channelSftp);
        downloadATMFiles("FFileUG", remoteDirectoryPathAtmUganda, channelSftp);
        log.info("***************** Finished attempting to download ATM files *****************");

        log.info("***************** Attempting to download ATM Equitel files *****************");
        downloadEquitelAirtimeFile("FinserveAirtime", channelSftp);
        downloadEquitelAirtimeFile("Fin_Finserve_Airtime", channelSftp);
        log.info("***************** Attempting to download Equitel files *****************");

        channelSftp.disconnect();
        session.disconnect();

    }

    @Scheduled(cron = "${files.cron.fourth}")
    public void executeFour() throws Exception {
        Session session = createSession(username, host, port, password);
        ChannelSftp channelSftp = setupSftpChannel(session);

        log.info("***************** Attempting to download ATM files *****************");
        downloadATMFiles("FFile", remoteDirectoryPathAtmKenya, channelSftp);
        downloadATMFiles("FFile_TZ", remoteDirectoryPathAtmTz, channelSftp);
        downloadATMFiles("FFileDRC", remoteDirectoryPathAtmDrc, channelSftp);
        downloadATMFiles("FFileRW", remoteDirectoryPathAtmRw, channelSftp);
        downloadATMFiles("FFileSS", remoteDirectoryPathAtmSs, channelSftp);
        downloadATMFiles("FFileUG", remoteDirectoryPathAtmUganda, channelSftp);
        log.info("***************** Finished attempting to download ATM files *****************");

        log.info("***************** Attempting to download ATM Equitel files *****************");
        downloadEquitelAirtimeFile("FinserveAirtime", channelSftp);
        downloadEquitelAirtimeFile("Fin_Finserve_Airtime", channelSftp);
        log.info("***************** Attempting to download Equitel files *****************");

        channelSftp.disconnect();
        session.disconnect();
    }

    @Scheduled(cron = "${files.cron.fifth}")
    public void executeFive() throws Exception {
        Session session = createSession(username, host, port, password);
        ChannelSftp channelSftp = setupSftpChannel(session);

        log.info("***************** Attempting to download ATM files *****************");
        downloadATMFiles("FFile", remoteDirectoryPathAtmKenya, channelSftp);
        downloadATMFiles("FFile_TZ", remoteDirectoryPathAtmTz, channelSftp);
        downloadATMFiles("FFileDRC", remoteDirectoryPathAtmDrc, channelSftp);
        downloadATMFiles("FFileRW", remoteDirectoryPathAtmRw, channelSftp);
        downloadATMFiles("FFileSS", remoteDirectoryPathAtmSs, channelSftp);
        downloadATMFiles("FFileUG", remoteDirectoryPathAtmUganda, channelSftp);
        log.info("***************** Finished attempting to download ATM files *****************");

        log.info("***************** Attempting to download ATM Equitel files *****************");
        downloadEquitelAirtimeFile("FinserveAirtime", channelSftp);
        downloadEquitelAirtimeFile("Fin_Finserve_Airtime", channelSftp);
        log.info("***************** Attempting to download Equitel files *****************");

        channelSftp.disconnect();
        session.disconnect();
    }

    public  String getFileName(String remoteDirectory, String desiredDate, String myFileName, ChannelSftp channelSftp) throws Exception {

        log.info("");

        Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(remoteDirectory);

        for (ChannelSftp.LsEntry entry : entries) {
            String fileName = entry.getFilename();
            String filePath = remoteDirectory + fileName;


            if (fileName.contains(myFileName) && fileName.contains(desiredDate)) {

                log.info("MY REMOTE FILE PATH ************************ {} ", filePath);

                return filePath;
            }
        }


        return null;
    }

    public  ArrayList<String> getFilePaths(String remoteDirectory, String desiredDate, ChannelSftp channelSftp) throws Exception {
        ArrayList<String> filePaths = new ArrayList<>();

        log.info("");

        Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(remoteDirectory);

        for (ChannelSftp.LsEntry entry : entries) {
            String fileName = entry.getFilename();
            String filePath = remoteDirectory + fileName;


            if (fileName.contains(desiredDate)) {


                log.info("MY REMOTE FILE PATH ************************ {} ", filePath);

                filePaths.add(filePath);
            }
        }

        return filePaths;
    }

    public String getRemotePath(String remoteDirectory, ChannelSftp channelSftp) throws Exception {

        log.info("");

        String parentDirectory = remoteDirectory.substring(0, remoteDirectory.lastIndexOf('/'));
        String partialDirectoryName = remoteDirectory.substring(remoteDirectory.lastIndexOf('/') + 1);

        // List the contents of the parent directory
        Vector<ChannelSftp.LsEntry> entries = channelSftp.ls(parentDirectory);

        // Loop through the entries to find the matching directory
        for (ChannelSftp.LsEntry entry : entries) {
            String fileName = entry.getFilename();
            if (fileName.startsWith(partialDirectoryName) && entry.getAttrs().isDir()) {
                return parentDirectory + "/" + fileName + "/";
            }
        }

        return "Not Found";
    }


    public ChannelSftp setupSftpChannel(Session session) throws JSchException, SftpException {

        try {
            // Avoid strict host key checking
            Properties config = new Properties();
            config.put("StrictHostKeyChecking", "no");
            session.setConfig(config);

            session.connect();

            ChannelSftp channelSftp = (ChannelSftp) session.openChannel("sftp");
            channelSftp.connect();

            return channelSftp;
        }catch (JSchException  e){
            log.error("Error setting up SFTP channel", e);

            if (session.isConnected()) {
                session.disconnect();
            }

            throw e;
        }


    }

    public  Session createSession(String username, String host, int port, String password) {
        JSch jsch = new JSch();
        try {
            Session session = jsch.getSession(username, host, port);
            session.setPassword(password);
            return session;
        } catch (Exception e) {
            // Handle exceptions (e.g., JSchException) as needed
           log.info("Error Creating SSH Session: {}", e.getMessage());
            return null;
        }
    }

    public static boolean doesRemoteFolderExist(ChannelSftp channelSftp, String remotePath) {
        try {
            channelSftp.cd(remotePath);
            return true;
        } catch (SftpException e) {
            return false;
        }
    }

    public static String formatReconDate(Date date, String datePattern) {
        SimpleDateFormat sdf = new SimpleDateFormat(datePattern);
        return sdf.format(date).toUpperCase();
    }
}