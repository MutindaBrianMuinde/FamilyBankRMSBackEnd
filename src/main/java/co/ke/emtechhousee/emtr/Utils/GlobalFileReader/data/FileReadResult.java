package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.w3c.dom.Element;

import java.util.List;

/**
 * Result object containing both processed transactions and raw file data.
 * Used for preview operations where raw data is needed for balance extraction.
 * Supports both text-based files (rawFileLines) and XML files (xmlElements).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileReadResult {
    private List<TransactionRecord> transactions;
    private List<String> rawFileLines;  // For delimited, fixed-width, XLSX files
    private List<Element> xmlElements;  // For XML files
}
