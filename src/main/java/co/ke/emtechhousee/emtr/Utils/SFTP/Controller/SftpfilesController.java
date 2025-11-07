package co.ke.emtechhousee.emtr.Utils.SFTP.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.SFTP.Service.SftpService;
import co.ke.emtechhousee.emtr.Utils.SFTP.Strategy.SftpFolderDownloadRequest;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.text.SimpleDateFormat;
import java.util.Date;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/sftp-files")
@RequiredArgsConstructor
public class SftpfilesController {

    private final SftpService sftpService;
    private final SourceLocationRepository sourceLocationRepository;

    @GetMapping("/download-file")
    public ResponseEntity<String> downloadFileFromSFTP(
            @RequestParam Long sourceLocationId,
            @RequestParam String dateStr,
            @RequestParam String fileType) throws Exception {

        SourceLocation location = sourceLocationRepository.findById(sourceLocationId)
                .orElseThrow(() -> new ResourceNotFoundException("Source Location not found!"));

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        Date date = sdf.parse(dateStr);

        sftpService.processSftpFiles(location, date, fileType);

        return ResponseEntity.ok("SFTP Download Triggered Successfully!");
    }

    @PostMapping("/download-folder")
    public ResponseEntity<?> downloadFolderFromSFTP(
            @RequestBody SftpFolderDownloadRequest request) throws Exception {

        SourceLocation location = sourceLocationRepository.findById(request.getSourceLocationId())
                .orElseThrow(() -> new ResourceNotFoundException("Source Location not found!"));

        sftpService.processSftpFolder(location, request);

        return ResponseEntity.ok("Folder download triggered!");
    }
}
