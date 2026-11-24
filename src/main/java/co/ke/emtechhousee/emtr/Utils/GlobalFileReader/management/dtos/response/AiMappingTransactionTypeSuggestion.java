package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * The AI model's recommendation for how debit/credit transaction types should be identified.
 * identifier is one of column (a Dr/Cr code column), amount_columns (separate debit/credit
 * amount columns), contains/starts_with/ends_with/regex (text matching) or static_type.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiMappingTransactionTypeSuggestion {
    private String identifier;
    /** 0-based source column holding the Dr/Cr code when identifier is "column". */
    private Integer columnIndex;
    /** The document's own header for the Dr/Cr column, when present. */
    private String sourceHeader;
    /** Values that mark a debit transaction (e.g. DR, D, DEBIT). */
    private List<String> debitIdentifiers = new ArrayList<>();
    /** Values that mark a credit transaction (e.g. CR, C, CREDIT). */
    private List<String> creditIdentifiers = new ArrayList<>();
    private String reason;
}
