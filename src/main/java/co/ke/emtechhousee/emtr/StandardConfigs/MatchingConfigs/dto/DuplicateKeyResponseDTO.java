package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;

import java.util.List;

public record DuplicateKeyResponseDTO(

        Long id,
        Long matchingConfigId,


        List<String> sourceColumns,


        List<String> destinationColumns


) {
}
