package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Result object for file processing operations.
 * Contains both transactions and extracted balances.
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class FileProcessingResult {
    private List<TransactionRecord> transactions;
    private Balances balances;
}
