package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.Data.Http.Response.DownloadFileResponse;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.Data.Http.Response.ReconFileManagementResponse;
import co.ke.emtechhousee.emtr.Utils.SFTP.SFTPService;
import com.jcraft.jsch.JSchException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/file-management")
@RequiredArgsConstructor
public class ReconFileManagementController {
    private final ReconFileManagementService reconFileManagementService;
    private final SFTPService sftpService;

    @GetMapping("/all-by-date")
    public ResponseEntity<ReconFileManagementResponse> getAllByFileDate(@RequestParam("date") String date, @RequestParam(required = false) String reconType){
        AtomicReference<ReconFileManagementResponse> response = new AtomicReference<>();
        if(Objects.equals(reconType, "ALL")){
            response.set(reconFileManagementService.findFileRecordsByDate(date));
        }else {
            response.set(reconFileManagementService.findFileRecordsByDateAndReconType(reconType, date));
        }
       return ResponseEntity.ok().body(response.get());
    }

    @GetMapping("/all-by-date-and-recon-type")
    public ResponseEntity<ReconFileManagementResponse> getAllByFileDateAndReconType(@RequestParam("date") String date, @RequestParam("recon-type") String reconType){
        return ResponseEntity.ok().body(reconFileManagementService.findFileRecordsByDateAndReconType(reconType, date));
    }

    @PostMapping("/download-file")
    public ResponseEntity<DownloadFileResponse> downloadFile(@RequestBody ReconFileManagement request) throws JSchException {
        return ResponseEntity.ok().body(sftpService.manuallyDownloadFile(request));
    }

    @PostMapping("/batch-file-download")
    public ResponseEntity<List<DownloadFileResponse>> batchFileDownload(@RequestBody List<ReconFileManagement> request) throws JSchException {
        return ResponseEntity.ok().body(sftpService.batchFileDownload(request));
    }
}
