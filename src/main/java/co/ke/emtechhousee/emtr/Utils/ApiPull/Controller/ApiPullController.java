package co.ke.emtechhousee.emtr.Utils.ApiPull.Controller;

import co.ke.emtechhousee.emtr.Utils.ApiPull.DTO.ApiPullResponse;
import co.ke.emtechhousee.emtr.Utils.ApiPull.Exceptions.ConfigurationNotFoundException;
import co.ke.emtechhousee.emtr.Utils.ApiPull.Service.ApiPullService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/api-pull")
@RequiredArgsConstructor
public class ApiPullController {

    private final ApiPullService dynamicApiPullService;

    @PostMapping("/gl/{glId}")
    public ResponseEntity<ApiPullResponse> pullGLData(
            @PathVariable Long glId,
            @RequestBody Map<String, String> request) {

        String date = request.get("date");
        String fileType = request.get("fileType");

        if (date == null || date.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parameter 'date' is required in the request body.");
        }
        if (fileType == null || fileType.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parameter 'fileType' is required in the request body.");
        }

        try {
            ApiPullResponse response = dynamicApiPullService.pullGLTransactions(glId, date, fileType);
            if ("ERROR".equals(response.getStatus())) {
                // Return a specific server error status if the service indicates a failure
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }
            return ResponseEntity.ok(response);
        } catch (ConfigurationNotFoundException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred during API pull: " + e.getMessage(), e);
        }
    }
}