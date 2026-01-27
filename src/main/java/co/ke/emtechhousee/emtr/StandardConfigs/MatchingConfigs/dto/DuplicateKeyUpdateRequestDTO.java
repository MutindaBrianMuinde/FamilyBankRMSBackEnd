package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import lombok.Data;

import java.util.List;

@Data
public class DuplicateKeyUpdateRequestDTO {
    private Long id;
    private List<String> sourceColumns;
    private  List<String> destinationColumns;
}
