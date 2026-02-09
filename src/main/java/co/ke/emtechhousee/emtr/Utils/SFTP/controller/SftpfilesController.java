package co.ke.emtechhousee.emtr.Utils.SFTP.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.SFTP.handler.ConnectionTestResponse;
import co.ke.emtechhousee.emtr.Utils.SFTP.service.SftpService;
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
    public ResponseEntity<ApiResponse<Void>> downloadFileFromSFTP(
            @RequestParam Long sourceLocationId,
            @RequestParam String dateStr) throws Exception {

        SourceLocation location = sourceLocationRepository.findById(sourceLocationId)
                .orElseThrow(() -> new ResourceNotFoundException("Source Location not found!"));

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);
        Date date = sdf.parse(dateStr);

        sftpService.processSftpFiles(location, date);

        ApiResponse<Void> response = ApiResponse.<Void>builder()
                .success(true)
                .result(null)
                .code(HttpStatus.OK.value())
                .message("SFTP download triggered successfully")
                .timestamp(LocalDateTime.now().toString())
                .build();

        return ResponseEntity.ok(response);
    }


    @PostMapping("/download-folder")
    public ResponseEntity<?> downloadFolderFromSFTP(
            @RequestParam Long sourceLocationId,
            @RequestParam String dateStr,
            @RequestParam(required = false, defaultValue = "true") boolean async) {

        try {
            SourceLocation location = sourceLocationRepository.findById(sourceLocationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Source Location not found!"));

            String sessionId = "sftp-" + UUID.randomUUID().toString().substring(0, 8);

            if (async) {
                CompletableFuture<Map<String, Object>> future =
                        sftpService.processSftpFolder(location, dateStr, sessionId);

                Map<String, Object> response = new HashMap<>();
                response.put("sessionId", sessionId);
                response.put("status", "PROCESSING");
                response.put("message", "Folder download started in background");
                response.put("progressUrl", "/api/v1/sftp-files/progress/" + sessionId);
                response.put("cancelUrl", "/api/v1/sftp-files/cancel/" + sessionId);
                response.put("timestamp", new Date());

                return ResponseEntity.accepted().body(response);
            } else {
                sftpService.processSftpFolderSync(location, dateStr);
                return ResponseEntity.ok("Folder download completed successfully");
            }

        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/progress/{sessionId}")
    public ResponseEntity<?> getDownloadProgress(@PathVariable String sessionId) {
        Map<String, Object> status = sftpService.getDownloadStatus(sessionId);

        if ("NOT_FOUND".equals(status.get("status"))) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(status);
        }

        return ResponseEntity.ok(status);
    }

    @PostMapping("/cancel/{sessionId}")
    public ResponseEntity<?> cancelDownload(@PathVariable String sessionId) {
        sftpService.cancelDownload(sessionId);

        Map<String, Object> response = new HashMap<>();
        response.put("sessionId", sessionId);
        response.put("status", "CANCELLED");
        response.put("message", "Download cancellation requested");
        response.put("timestamp", new Date());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/test-connection")
    public ResponseEntity<ConnectionTestResponse> testSftpConnection(
            @RequestBody SftpConnectionTestRequest request) {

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