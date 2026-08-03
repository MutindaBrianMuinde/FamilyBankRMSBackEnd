package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum BalanceSourceType {
    FILE_EXTRACTION("FILE_EXTRACTION"),
    DATABASE_QUERY("DATABASE_QUERY"),
    CALCULATED("CALCULATED");

    private final String value;
}
