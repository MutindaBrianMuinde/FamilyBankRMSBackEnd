package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GFRTrantypeFilterRequest {
    private Long id;
    private String colName;
    private String tranTypeIdentifier; // 1. amount_columns, 2.column, 3.contains, 4.starts_with, 5.ends_with, 6.regex
    private String tranTypeIdentifierValue;
    private String staticTranType;
    private String debitIdentifier;
    private String creditIdentifier;
}
