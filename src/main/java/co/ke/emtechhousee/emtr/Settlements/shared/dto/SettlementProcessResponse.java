package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class SettlementProcessResponse {
    private String status;
    private String message;
    private String resolvedFilePath;
    private int totalLinesRead;
    private int totalInserted;
    private int totalSkipped;
}