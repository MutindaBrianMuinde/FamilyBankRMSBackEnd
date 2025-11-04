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
        private int skipLines;
        private int sheetIndex;
        private int totalColumns;
        private String delimiter;
        private String amountFormat; // "single_with_type", "dual"
        private Map<String, Column> columns;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Column {
        private String colName;
        private Integer index;
        private String header;
        private String format;
        private boolean mandatory = true;
    }


    public static   ProductsConfig loadFromFile(String filepath) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        return mapper.readValue(new File(filepath), ProductsConfig.class);
    }
}

