package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto;

import lombok.Data;
import java.util.List;

/**
 * DTO for GL Configuration as per QUERY_BUILDER_GUIDE.md
 * Used for creating/updating GL line configurations via API
 */
@Data
public class GlConfigDto {
    private String lineCode;
    private String displayName;
    private String glNumber;
    private String countryCode;
    private String lineType;                 // AMOUNT, TOTAL, VARIANCE, etc.
    private String postingNarrationPrefix;   // will be expanded with {DATE}
    private String entryType;                // DEBIT/CREDIT
    private Boolean hasLocalCurrency;
    private String localCurrencyCode;
    private Boolean hasInternationalCurrency;
    private String internationalCurrencyCode;
    private Boolean calculateRate;
    private Boolean showInReport;
    private Boolean active;
    private Integer displayOrder;
    private String groupName;
    private String postingGl;
    private List<QueryComponentDto> localCurrencyQueries;
    private List<QueryComponentDto> internationalCurrencyQueries;
}
