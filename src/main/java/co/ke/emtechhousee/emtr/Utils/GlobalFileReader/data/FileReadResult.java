package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Result object containing both processed transactions and raw file lines.
 * Used for preview operations where raw lines are needed for balance extraction.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileReadResult {
    private List<TransactionRecord> transactions;
    private List<String> rawFileLines;
}
