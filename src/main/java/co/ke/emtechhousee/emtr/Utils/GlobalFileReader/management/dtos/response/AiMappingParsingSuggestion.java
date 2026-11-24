package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The AI model's recommendation for how this file should be parsed on future reads.
 * method is one of DELIMITED, REGEX, FIXED_WIDTH or AI (only a vision model can reliably read it).
 * delimiter is the suggested separator character (DELIMITED) or a regex pattern (REGEX);
 * amountFormat is SPLIT_COLUMNS (separate debit/credit amount columns) or SINGLE_COLUMN
 * (one signed amount column); totalColumns is the column count of the transaction table.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiMappingParsingSuggestion {
    private String method;
    private String reason;
    private String delimiter;
    private String amountFormat;
    private Integer totalColumns;
}
