package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GFRLineFilterRequest {
    private Long id;
    private String lineIdentifierType; // 1. starts_with, 2.ends_with, 3.contains, 4., 5.regex, 6.all
    private String lineIdentifierValue;
    private Integer skipHeaderLines;
    private Integer skipFooterLines;
}
