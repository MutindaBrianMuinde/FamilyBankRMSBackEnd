package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.Data;

import java.util.List;

@Data
public class AiMappingRequest {
    private String fileName;
    private String fileType;
    private String parsingMethod;
    private String delimiter;
    private List<String> sampleLines;
    private List<Object> headers;
    private List<List<Object>> rows;
    private List<AiMappingField> fields;
}
