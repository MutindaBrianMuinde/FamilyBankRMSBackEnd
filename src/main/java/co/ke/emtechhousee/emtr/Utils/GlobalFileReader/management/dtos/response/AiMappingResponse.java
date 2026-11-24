package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiMappingResponse {
    private String model;
    private String fileName;
    /** Text extracted from the uploaded document (or the supplied sample), for the original-file view. */
    private String extractedText;
    private List<AiMappingSuggestion> suggestions = new ArrayList<>();
    /** Data rows the model read from the document, for the output preview (scanned files have no parsed rows). */
    private List<List<String>> sampleRows = new ArrayList<>();
    /** How the model read the document: skipped header/footer lines and transaction count. */
    private AiMappingDocumentInfo document;
    /** Recommended parsing approach for future reads (DELIMITED / REGEX / FIXED_WIDTH / AI). */
    private AiMappingParsingSuggestion parsingSuggestion;
    /** Recommended debit/credit transaction-type identification. */
    private AiMappingTransactionTypeSuggestion transactionType;
    private String message;
}
