package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class Balances {
    private Double openingBalance;
    private Double closingBalance;
    private String account;
    private String fileType;
    private String tag;

    // Metadata about extraction success
    private boolean openingExtractionSucceeded;
    private boolean openingUsedFallback;
    private boolean closingExtractionSucceeded;
    private boolean closingUsedFallback;
}
