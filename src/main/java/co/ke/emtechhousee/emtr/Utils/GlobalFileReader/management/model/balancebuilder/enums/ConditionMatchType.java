package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum ConditionMatchType {
    CONTAINS("CONTAINS"),
    EQUALS("EQUALS"),
    STARTS_WITH("STARTS_WITH"),
    ENDS_WITH("ENDS_WITH"),
    REGEX("REGEX"),
    IS_EMPTY("IS_EMPTY"),
    IS_NOT_EMPTY("IS_NOT_EMPTY");

    private final String value;
}
