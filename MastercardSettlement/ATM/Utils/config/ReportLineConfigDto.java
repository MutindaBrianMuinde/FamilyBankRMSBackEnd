package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;

/**
 * DTO containing only columns used by report generation and posting writer.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportLineConfigDto {
    private String lineCode;                 // line_code
    private String displayName;              // display_name
    private String glNumber;                 // gl_number
    private String postingGl;                // posting_gl
    private String countryCode;              // country_code
    private String currencyCode;             // currency_code
    private String lineType;                 // line_type
    private String postingNarrationPattern;  // posting_narration_pattern
    private String sqlQuery;                 // sql_query
    private String entryType;                // entry_type
    private Integer displayOrder;            // display_order
    private Boolean showInReport;            // show_in_report
    private Boolean active;                  // active
    private String groupName;                // group_name
    private String localAmountSql;           // local_amount_sql
    private Boolean calculateRate;           // calculate_rate
}

