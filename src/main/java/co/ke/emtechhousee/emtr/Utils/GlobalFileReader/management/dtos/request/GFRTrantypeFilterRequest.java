package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GFRTrantypeFilterRequest {
    private Long id;
    private String colName;
    private String tranTypeIdentifier; // 1. amount_columns, 2.column, 3.contains, 4.starts_with, 5.ends_with, 6.regex
    private String tranTypeIdentifierValue;
    private String staticTranType;
    private String debitIdentifier;  // Legacy single identifier (backward compat)
    private String creditIdentifier; // Legacy single identifier (backward compat)

    // Array-based identifiers (new)
    private List<String> debitIdentifiers = new ArrayList<>();
    private List<String> creditIdentifiers = new ArrayList<>();

    // Negative amount handling (new)
    private Boolean hasNegativeAmounts = false;
    private String negativeAmountHandling = "ignore"; // ignore, invert_type, negatives_as_debit, negatives_as_credit

    // Unmatched transaction type fallback (new)
    private String unmatchedTranType = "unknown"; // unknown, debit, credit

    // Per-side identification methods (new)
    private String debitIdentifierMethod;  // column, contains, starts_with, ends_with, regex (null = use tranTypeIdentifier)
    private String creditIdentifierMethod; // column, contains, starts_with, ends_with, regex (null = use tranTypeIdentifier)
}
