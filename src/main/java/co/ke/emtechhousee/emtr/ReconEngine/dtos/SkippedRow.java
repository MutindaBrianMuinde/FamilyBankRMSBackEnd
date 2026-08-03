package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.enums.SkipReason;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class SkippedRow {
    private final int rowNumber;        // 1-based, matches Excel row number
    private final SkipReason reason;
    private final String rawDate;
    private final String rawAmount;
    private final String rawNarration;
    private final String rawRef;
    private final String potentiallyValid; // human-readable hint
}