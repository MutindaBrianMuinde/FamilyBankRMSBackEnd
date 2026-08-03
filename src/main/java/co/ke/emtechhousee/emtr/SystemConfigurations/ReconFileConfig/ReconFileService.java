package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.Http.Response.FileConfigEntityResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig.ReconFileType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig.SubsidiaryType;
import jakarta.annotation.PostConstruct;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileNotFoundException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconFileService {
    @Value("${project-dir}")
    private String rootDir;
    private final ReconFileRepository reconFileRepository;



    public List<ReconFileType> reconTypes(){
//        return Arrays.stream(ReconType.values())
//                .map(s -> ReconFileType.builder().reconType(s.getReconType()).build())
//                .collect(Collectors.toList());
        return new ArrayList<>();
    }

    public List<ReconFileType> reconTypesAndSubsidiaries(){
//        return Arrays.stream(ReconType.values())
//                .map(s -> ReconFileType.builder()
//                        .reconType(s.getReconType())
//                        .subsidiary(s.getSubsidiary())
//                        .build())
//                .collect(Collectors.toList());
        return new ArrayList<>();
    }

    public List<SubsidiaryType> subsidiaryTypes(){
//        return Arrays.stream(SubsidiaryEnum.values())
//                .map(s -> SubsidiaryType.builder()
//                        .subsidiary(s.getSubsidiaryName()).build())
//                .collect(Collectors.toList());
        return new ArrayList<>();
    }
//    @Bean
    public void autoOnBoardReconFileConfigurations(List<ReconFileConfig> configs){
//        reconFileRepository.deleteAll();

//        List<ReconFileConfig> configs = fileProperties();
        List<ReconFileConfig> fileConfigs = new ArrayList<>();

        log.info("Number of configurations {}", configs.size());

        configs.forEach(property -> {
            reconFileRepository.findReconFileConfigByFileNameAndReconType(property.getFileName(), property.getReconType()).ifPresentOrElse(reconFileConfig -> {
                //todo :: Handle file property already exists
            }, () -> {
                ReconFileConfig reconFileConfig = new ReconFileConfig();

                reconFileConfig.setFileName(property.getFileName());
                reconFileConfig.setFileType(property.getFileType());
                reconFileConfig.setFileExtension(property.getFileExtension());
                reconFileConfig.setReconType(property.getReconType());
                reconFileConfig.setFileDateFormat(property.getFileDateFormat());
                reconFileConfig.setRemoteFilePath(property.getRemoteFilePath());
                reconFileConfig.setLocalFilePath(rootDir + property.getLocalFilePath());
                fileConfigs.add(reconFileConfig);

            });
        });

        reconFileRepository.saveAll(fileConfigs);

    }

    public FileConfigEntityResponse createFileConfiguration(@NonNull String fileName, @NonNull String fileType, @NonNull String fileExtension, @NonNull String reconType, @NonNull String fileDateFormat, @NonNull String remoteFilePath, @NonNull String localFilePath){
        AtomicReference<FileConfigEntityResponse> res = new AtomicReference<>();
            AtomicReference<ReconFileConfig> config = new AtomicReference<>(new ReconFileConfig());

            config.get().setFileName(fileName);
            config.get().setFileType(fileType);
            config.get().setFileExtension(fileExtension);
            config.get().setReconType(reconType);
            config.get().setFileDateFormat(fileDateFormat);
            config.get().setRemoteFilePath(remoteFilePath);
            config.get().setLocalFilePath(localFilePath);

            config.set(reconFileRepository.save(config.get()));

            res.set(FileConfigEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("File configuration added successfully").build());

        return res.get();
    }

    public FileConfigEntityResponse updateFileConfiguration(@NonNull Long id, @NonNull String fileName, @NonNull String fileType, @NonNull String fileExtension, @NonNull String reconType, @NonNull String fileDateFormat, @NonNull String remoteFilePath, @NonNull String localFilePath){
        AtomicReference<FileConfigEntityResponse> res = new AtomicReference<>();

        reconFileRepository.findById(id).ifPresentOrElse(roleConfig -> {
            AtomicReference<ReconFileConfig> config = new AtomicReference<>(roleConfig);

            config.get().setFileName(fileName);
            config.get().setFileType(fileType);
            config.get().setFileExtension(fileExtension);
            config.get().setReconType(reconType);
            config.get().setFileDateFormat(fileDateFormat);
            config.get().setRemoteFilePath(remoteFilePath);
            config.get().setLocalFilePath(localFilePath);

            config.set(reconFileRepository.save(config.get()));

            res.set(FileConfigEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("ATM updated successfully").build());

        }, () -> {

            log.info("File config with the id  {} does not exist", id);

            res.set(FileConfigEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("File config with the id %s does not exist", id)).build());

        });

        return res.get();
    }

    public List<ReconFileConfig> getAllFileConfigurations(){
        AtomicReference<List<ReconFileConfig>> res = new AtomicReference<>();

        res.set(reconFileRepository.findAll());
        return res.get();
    }

    public List<ReconFileConfig> getFileConfigurationsByReconType(String reconType){
        AtomicReference<List<ReconFileConfig>> res = new AtomicReference<>();

        res.set(reconFileRepository.findAllByReconType(reconType));
        return res.get();
    }

    public ReconFileConfig getConfigFileById(@NonNull Long id){
        AtomicReference<ReconFileConfig> res = new AtomicReference<>();

        reconFileRepository.findById(id).ifPresent(res::set);

        return res.get();
    }

    public FileConfigEntityResponse deleteConfig(@NonNull Long id){
        AtomicReference<FileConfigEntityResponse> res = new AtomicReference<>();

        reconFileRepository.findById(id).ifPresentOrElse(roleConfig -> {
            reconFileRepository.deleteById(id);

            res.set(FileConfigEntityResponse.builder().statusCode(HttpStatus.CREATED.value()).message("ATM updated successfully").build());

        }, () -> {

            log.info("File config with the id  {} does not exist", id);

            res.set(FileConfigEntityResponse.builder().statusCode(HttpStatus.BAD_REQUEST.value()).message(String.format("File config with the id %s does not exist", id)).build());

        });

        return res.get();
    }
    public File variableFilepath(String reconType,String fileType, Date date,Boolean handlesWeekend) throws FileNotFoundException {
        Optional<ReconFileConfig> fileConfigCheck = reconFileRepository.findByReconTypeAndFileType(reconType,fileType);
        log.info("Recon Type: {}, File Type: {}", reconType, fileType);
        if (!fileConfigCheck.isPresent()){
            throw  new FileNotFoundException("Required Reconciliation file not found check file configuration");
        }

        ReconFileConfig fileConfig = fileConfigCheck.get();

        File dir2 = new File( fileConfig.getLocalFilePath());
        SimpleDateFormat sdf1 = new SimpleDateFormat(fileConfig.getFileDateFormat());
        String formattedDate = sdf1.format(date);
        String expectedName = fileConfig.getFileName().toLowerCase();
        String expectedExt = fileConfig.getFileExtension().toLowerCase();
        String expectedDate = formattedDate.toLowerCase();
        File file = null;
        File[] foundFiles;
        String fullFilePath = fileConfig.getLocalFilePath()
                + fileConfig.getFileName()
                + formattedDate
                + fileConfig.getFileExtension();
        log.info("Attempting to read file at path {}", fullFilePath);
        foundFiles = dir2.listFiles((dir, name) ->
                name.toLowerCase().contains(expectedName) &&
                        name.toLowerCase().endsWith(expectedExt) &&
                        name.toLowerCase().contains(expectedDate)
        );
        log.info("FilePath" + Arrays.toString(foundFiles));
        if (handlesWeekend && foundFiles == null) {
            int maxDaysToCheck = 5;
            int daysChecked = 0;
            Calendar nextDayCalendar = Calendar.getInstance();
            nextDayCalendar.setTime(date);
            while (foundFiles == null && daysChecked < maxDaysToCheck) {
                nextDayCalendar.add(Calendar.DAY_OF_MONTH, 1);
                Date nextDay = nextDayCalendar.getTime();
                foundFiles = dir2.listFiles((dir, name) -> name.contains(fileConfig.getFileName()) && name.endsWith(fileConfig.getFileExtension()) && name.contains(sdf1.format(nextDay)));
                daysChecked++;
            }
        }
        if (foundFiles == null || foundFiles.length == 0){
            throw  new FileNotFoundException(fileConfig.getReconType() + " " + fileConfig.getFileType()+ "File Not Found. Check File Configuration and ensure the necessary files have been loaded for processing");
        }else {
            file = foundFiles[0];
            return file;

        }

    }

//    @PostConstruct
    public void autoOnBoardReconFileConfigurations() {
        autoOnBoardReconFileConfigurations(fileProperties());
    }


    public List<ReconFileConfig> fileProperties() {
        List<String> codes = reconFileRepository.findAllCodes();
        HashMap<String, FileConfig> fileConfig2HashMap = AllFileConfigs.getAllFileConfigs();

        Set<String> keys = fileConfig2HashMap.keySet();

        List<ReconFileConfig> reconFileConfigsToSave = new ArrayList<>();

        for (String key: keys) {
            if (!codes.contains(key.toLowerCase())) {
                FileConfig s = fileConfig2HashMap.get(key);
                reconFileConfigsToSave.add(ReconFileConfig.builder()
                        .code(key)
                        .fileName(s.getFileName())
                        .fileType(s.getFileType())
                        .fileExtension(s.getFileExtension())
                        .reconType(s.getReconType())
                        .fileDateFormat(s.getFileDateFormat())
                        .remoteFilePath(s.getRemoteFilePath())

//                        .localFilePath(StringHelper.appendFileNameToPath(rootDir, s.getLocalFilePath())).build());

                        .localFilePath(s.getLocalFilePath()).build());
            }

        }

        return reconFileConfigsToSave;
    }

}
