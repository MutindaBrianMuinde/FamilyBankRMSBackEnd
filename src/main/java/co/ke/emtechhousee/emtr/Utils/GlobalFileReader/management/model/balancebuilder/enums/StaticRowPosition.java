package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum StaticRowPosition {
    FIRST("FIRST"),
    LAST("LAST"),
    SPECIFIC("SPECIFIC");

    private final String value;
}
