package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProductsConfig {

    //this one defined the recon-type eg paypal or moneygram or airtime etc
    private Map<String, Map<String, RecontypeConfig>> products;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RecontypeConfig {
        private List<FileTypeConfig> fileTypes; //this describes the file types i.e cant be finacle, thirdparty etc
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class FileTypeConfig {
        private String type;
        private int sheetIndex;
        private int totalColumns;
        private String delimiter;
        private String customDelimiter;
        private String parsingMethod;
        private String amountFormat; // "single_with_type", "dual"
        private Map<String, Column> columns;
        private LineFilter lineFilter;
        private TrantypeFilter trantypeFilter;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Column {
        private String colName;
        private Integer index;
        private Integer startPosition;
        private Integer endPosition;
        private String header;
        private String format;
        private boolean mandatory = true;
        private String type;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LineFilter {
        private String identifier; // 1. starts_with, 2.ends_with, 3.contains, 4., 5.regex, 6.all
        private String value;
        private Integer skipHeaderLines;
        private Integer skipFooterLines;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TrantypeFilter {
        private String identifier; // 1. amount_columns, 2.column, 3.contains, 4.starts_with, 5.ends_with, 6.regex
        private String identifierValue;
        private Integer colName;
        private String debitIdentifier;
        private String creditIdentifier;
    }

    public static   ProductsConfig loadFromFile(String filepath) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.readValue(new File(filepath), ProductsConfig.class);
    }
}

