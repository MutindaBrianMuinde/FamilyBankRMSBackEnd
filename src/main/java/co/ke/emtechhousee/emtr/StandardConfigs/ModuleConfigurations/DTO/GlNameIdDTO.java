package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import java.util.Map;

public record GlNameIdDTO(Long id, String name, String account, Map<String, GlAnalyticsValueDTO> analytics) {
}
