package co.ke.emtechhousee.emtr.Utils.GPGdecription;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("api/v1/pgp")
@CrossOrigin
public class GpgDecryptionController {

    private final GpgDecryptionService gpgDecryptionService;

    /**
     * POST /api/v1/pgp/decrypt
     *
     * Upload a PGP-encrypted file and a source directory path.
     * The file is decrypted using the Family Bank private key (passphrase: visa2014)
     * and the decrypted output is saved back into the same source directory.
     *
     * @param file            the PGP-encrypted file to decrypt
     * @param sourceDirectory the folder path where the decrypted file will be saved
     * @return JSON with the path of the saved decrypted file
     */
    @PostMapping(value = "/decrypt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> decryptFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam("sourceDirectory") String sourceDirectory) {

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest().body(
                    EntityResponse.builder()
                            .message("No file provided. Please upload a PGP-encrypted file.")
                            .statusCode(HttpStatus.BAD_REQUEST.value())
                            .build()
            );
        }

        if (sourceDirectory == null || sourceDirectory.isBlank()) {
            return ResponseEntity.badRequest().body(
                    EntityResponse.builder()
                            .message("sourceDirectory is required. Provide the folder path where the decrypted file should be saved.")
                            .statusCode(HttpStatus.BAD_REQUEST.value())
                            .build()
            );
        }

        try {
            List<String> savedPaths = gpgDecryptionService.decrypt(file, sourceDirectory);

            String message = savedPaths.size() == 1
                    ? "File decrypted and saved to: " + savedPaths.get(0)
                    : "File decrypted and " + savedPaths.size() + " files extracted to: " + sourceDirectory;

            return ResponseEntity.ok(
                    EntityResponse.builder()
                            .message(message)
                            .entity(savedPaths)
                            .statusCode(HttpStatus.OK.value())
                            .build()
            );

        } catch (Exception e) {
            log.error("GPG decryption failed for file '{}': {}", file.getOriginalFilename(), e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                    EntityResponse.builder()
                            .message("Decryption failed: " + e.getMessage())
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build()
            );
        }
    }
}





