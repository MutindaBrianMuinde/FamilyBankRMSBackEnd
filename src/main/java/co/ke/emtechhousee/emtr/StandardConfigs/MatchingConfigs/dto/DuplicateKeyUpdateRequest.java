package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import java.util.List;

public record DuplicateKeyUpdateRequest(
        Long id,
        List<String> sourceColumns,
        List<String> destinationColumns
) {
}
