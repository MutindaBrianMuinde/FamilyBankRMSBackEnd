package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.Data;

import java.util.List;

@Data
public class AiRegexRequest {
    private List<Sample> samples;

    @Data
    public static class Sample {
        private String value;
        private String expected;
    }
}
