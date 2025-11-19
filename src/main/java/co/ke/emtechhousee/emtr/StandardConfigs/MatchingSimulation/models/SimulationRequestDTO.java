package co.ke.emtechhousee.emtr.StandardConfigs.MatchingSimulation.models;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SimulationRequestDTO {
    private Long glMaintenanceId; // Use GL Maintenance ID to fetch matching config
    private List<Map<String, Object>> sourceAData; // Core Banking data
    private List<Map<String, Object>> sourceBData; // Third Party data
}