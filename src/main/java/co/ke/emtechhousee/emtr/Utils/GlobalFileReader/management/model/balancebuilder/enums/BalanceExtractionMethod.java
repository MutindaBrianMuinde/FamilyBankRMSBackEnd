package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum BalanceExtractionMethod {
    RUNNING_BALANCE("RUNNING_BALANCE"),
    STATIC_VALUE("STATIC_VALUE"),
    ROW_IDENTIFIER("ROW_IDENTIFIER"),
    CALCULATION("CALCULATION"),
    CALCULATE_FROM_TRANSACTIONS("CALCULATE_FROM_TRANSACTIONS"),
    DATABASE_QUERY_BALANCE("DATABASE_QUERY_BALANCE"),
    REGEX_EXTRACTION("REGEX_EXTRACTION"),
    XML_EXTRACTION("XML_EXTRACTION");

    private final String value;
}
