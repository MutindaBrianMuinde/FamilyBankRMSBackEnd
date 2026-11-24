package co.ke.emtechhousee.emtr.Utils.Sftp.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.Sftp.enums.ConflictPolicy;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.ConnectionTestResponse;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.FileConflictException;
import co.ke.emtechhousee.emtr.Utils.Sftp.handler.FileConflictHandler;
import co.ke.emtechhousee.emtr.Utils.Sftp.service.SftpService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/sftp-files")
@RequiredArgsConstructor
public class SftpfilesController {

    private final SftpService sftpService;
    private final SourceLocationRepository sourceLocationRepository;

    @GetMapping("/download-file")
    public ResponseEntity<ApiResponse<Map<String, Object>>> downloadFileFromSFTP(@RequestParam Long sourceLocationId, @RequestParam String dateStr, @RequestParam(required = false) String jobId, @RequestParam(required = false) ConflictPolicy onConflict) throws Exception {

        SourceLocation location = sourceLocationRepository.findById(sourceLocationId)
                .orElseThrow(() -> new ResourceNotFoundException("Source Location not found!"));

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        Date date = sdf.parse(dateStr);

        String effectiveJobId = (jobId != null && !jobId.isBlank()) ? jobId : UUID.randomUUID().toString();

        try {
            FileConflictHandler.Outcome outcome = sftpService.processSftpFiles(location, date, false, effectiveJobId, onConflict);

            String message = outcome == FileConflictHandler.Outcome.SKIPPED
                    ? "File already exists, skipped"
                    : "SFTP download completed: " + outcome;

            ApiResponse<Map<String, Object>> response = ApiResponse.<Map<String, Object>>builder()
                    .success(true)
                    .result(Map.of("jobId", effectiveJobId, "outcome", outcome.name()))
                    .code(HttpStatus.OK.value())
                    .message(message)
                    .timestamp(LocalDateTime.now().toString())
                    .build();
            return ResponseEntity.ok(response);

        } catch (FileConflictException e) {
            Map<String, Object> result = new LinkedHashMap<>(e.getDetails());
            result.put("jobId", effectiveJobId);

            ApiResponse<Map<String, Object>> response = ApiResponse.<Map<String, Object>>builder()
                    .success(false)
                    .result(result)
                    .code(HttpStatus.CONFLICT.value())
                    .message(e.getMessage() + "\nChoose one of allowed actions")
                    .timestamp(LocalDateTime.now().toString())
                    .build();

            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
    }


    @PostMapping("/download-folder")
    public ResponseEntity<ApiResponse<Map<String, Object>>> downloadFolderFromSFTP(@RequestParam Long sourceLocationId, @RequestParam String dateStr, @RequestParam(required = false) String jobId) {

        SourceLocation location = sourceLocationRepository.findById(sourceLocationId).orElseThrow(() -> new ResourceNotFoundException("Source Location not found"));

        String effectiveJobId = (jobId != null && !jobId.isBlank()) ? jobId : UUID.randomUUID().toString();
        sftpService.processSftpFolderAsync(location, dateStr, effectiveJobId, false);

        ApiResponse<Map<String, Object>> response = ApiResponse.<Map<String, Object>>builder()
                .success(true)
                .code(HttpStatus.ACCEPTED.value())
                .message("Remote directory verified. Folder download started in background.")
                .result(Map.of("jobId", effectiveJobId, "status", "ACCEPTED"))
                .timestamp(LocalDateTime.now().toString())
                .build();

        return ResponseEntity.accepted().body(response);
    }



    @PostMapping("/test-connection")
    public ResponseEntity<ConnectionTestResponse> testSftpConnection(@RequestBody SftpConnectionTestRequest request) {

        try {
            SourceLocation tempLocation = SourceLocation.builder()
                    .sourceType(SourceType.SFTP)
                    .hostname(request.getHostname())
                    .port(request.getPort())
                    .username(request.getUsername())
                    .password(request.getPassword())
                    .remotePath(request.getRemotePath())
                    .localPath(request.getLocalPath())
                    .build();

            ConnectionTestResponse response = sftpService.testSftpConnection(tempLocation);

            HttpStatus httpStatus = response.isSuccess() ?
                    HttpStatus.OK : HttpStatus.BAD_REQUEST;

            return ResponseEntity.status(httpStatus).body(response);

        } catch (Exception e) {

            ConnectionTestResponse errorResponse = ConnectionTestResponse.failure(
                    "Unexpected error: " + e.getMessage(),
                    "INTERNAL_ERROR"
            );

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse);
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SftpConnectionTestRequest {
        private String hostname;
        private Integer port;
        private String username;
        private String password;
        private String remotePath;
        private String localPath;
    }
}