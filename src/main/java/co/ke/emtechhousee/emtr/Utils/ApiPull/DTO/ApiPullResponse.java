package co.ke.emtechhousee.emtr.Utils.ApiPull.DTO;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ApiPullResponse {
    private String status; // SUCCESS or ERROR
    private Long glId;
    private String date;
    private String apiUrl;
    private String savedFilePath;
    private int recordsFetched;
    private int recordsSaved;
    private String contentType;
    private long executionTimeMs;
    private String message;
}