package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

import java.util.List;

@NoArgsConstructor
@AllArgsConstructor
@Data
public class ModuleResponse {
    private Long id;
    private String glName;
    private String glNumber;
    private String statementAccountNumber;
    private String approvalStatus;
    private Boolean status;
    private Boolean allowFileMiss;
    private BigDecimal tolerance;
    private List<String> currencyNames;
}
