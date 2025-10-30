package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.Data.Http.Response.ReconFileManagementResponse;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconFileManagementService {
    private final ReconFileManagementRepo reconFileManagementRepo;

    public ReconFileManagement keepFileRecord(@NonNull String fileName, @NonNull Date fileDate, @NonNull String reconType,  @NonNull String fileType, boolean filesLoaded) {
        AtomicReference<ReconFileManagement> response = new AtomicReference<>(new ReconFileManagement());
        reconFileManagementRepo.findByFileName(fileName).ifPresentOrElse(reconFileManagement -> {
            AtomicReference<ReconFileManagement> fileManagement = new AtomicReference<>(reconFileManagement);

            fileManagement.set(reconFileManagementRepo.save(fileManagement.get()));

        }, () -> {
            AtomicReference<ReconFileManagement> fileManagement = new AtomicReference<>(new ReconFileManagement());
            fileManagement.get().setFileName(fileName);
            fileManagement.get().setFileDate(fileDate);
            fileManagement.get().setReconType(reconType);
            fileManagement.get().setFileLoaded(filesLoaded);
            fileManagement.get().setFileType(fileType);

            fileManagement.set(reconFileManagementRepo.save(fileManagement.get()));
            response.set(fileManagement.get());
        });
        return response.get();
    }

    public void keepFileRecord(ReconFileManagement reconFileManagement) {
        AtomicReference<ReconFileManagement> response = new AtomicReference<>();
        reconFileManagementRepo.findByFileName(reconFileManagement.getFileName()).ifPresentOrElse(reconFile -> {
            AtomicReference<ReconFileManagement> fileManagement = new AtomicReference<>(reconFile);

            fileManagement.set(reconFileManagementRepo.save(fileManagement.get()));
            response.set(reconFile);
        }, () -> {
            AtomicReference<ReconFileManagement> fileManagement = new AtomicReference<>(new ReconFileManagement());
            fileManagement.get().setFileName(reconFileManagement.getFileName());
            fileManagement.get().setFileDate(reconFileManagement.getFileDate());
            fileManagement.get().setReconType(reconFileManagement.getReconType());
            fileManagement.get().setFileLoaded(reconFileManagement.getFileLoaded());
            fileManagement.get().setFileType(reconFileManagement.getFileType());
            fileManagement.get().setLocalFilePath(reconFileManagement.getLocalFilePath());
            fileManagement.get().setRemoteFilePath(reconFileManagement.getRemoteFilePath());

            fileManagement.set(reconFileManagementRepo.save(fileManagement.get()));

            response.set(fileManagement.get());
        });
        response.get();
    }

    public ReconFileManagement findByFileName(String fileName){
        AtomicReference<ReconFileManagement> response = new AtomicReference<>();
        this.reconFileManagementRepo.findByFileName(fileName).ifPresentOrElse(response::set, () -> {
            AtomicReference<ReconFileManagement> fileManagement = new AtomicReference<>(new ReconFileManagement());
            fileManagement.get().setFileName(fileName);
            fileManagement.get().setFileLoaded(false);

            response.set(fileManagement.get());
        });

        return response.get();
    }


    public ReconFileManagementResponse findFileRecordsByDate(String dateString){
        AtomicReference<ReconFileManagementResponse> response = new AtomicReference<>();
        List<ReconFileManagement> files = new ArrayList<>();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        files = reconFileManagementRepo.fetchByFileDate(dateString);
//        try {
//            Date date = dateFormat.parse(dateString);
//            System.out.println("Parsed Date: " + date);
//
//            files = reconFileManagementRepo.findAllByFileDate(date);
//        } catch (ParseException e) {
//            e.printStackTrace();
//        }

        if(!files.isEmpty()){
            response.set(ReconFileManagementResponse.builder().message("Records Found").status(HttpStatus.OK.value()).data(files).build());
        }else {
            response.set(ReconFileManagementResponse.builder().message("Records Not Found").status(HttpStatus.OK.value()).build());
        }


        return response.get();
    }

    public ReconFileManagementResponse findFileRecordsByDateAndReconType(String reconType, String dateString){
        AtomicReference<ReconFileManagementResponse> response = new AtomicReference<>();
        List<ReconFileManagement> files = new ArrayList<>();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        files = reconFileManagementRepo.fetchByReconTypeAndAndFileDate(reconType, dateString);
//        try {
//            Date date = dateFormat.parse(dateString);
//            System.out.println("Parsed Date: " + date);
//
//            files = reconFileManagementRepo.findAllByReconTypeAndAndFileDate(reconType, date);
//        } catch (ParseException e) {
//            e.printStackTrace();
//        }

        if(!files.isEmpty()){
            response.set(ReconFileManagementResponse.builder().message("Records Found").status(HttpStatus.OK.value()).data(files).build());
        }else {
            response.set(ReconFileManagementResponse.builder().message("Records Not Found").status(HttpStatus.OK.value()).build());
        }


        return response.get();
    }

}
