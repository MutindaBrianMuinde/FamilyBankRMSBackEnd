package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ProcessType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ReconType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;


@Data
@NoArgsConstructor
@AllArgsConstructor
public class GlMaintenanceDTO {

    private Long id;

    @NotBlank(message = "GL Name is required")
    private String glName;

    @NotBlank(message = "GL Number is required")
    private String glNumber;

    private String statementAccountNumber;

    @NotNull(message = "Subsidiary ID is required")
    private Long subsidiaryId;
    
    private String subsidiaryName;

    @NotNull(message = "Currency ID is required")
    private Long currencyId;
    
    private String currencyName;

    @NotNull(message = "Module Type ID is required")
    private Long moduleTypeId;
    
    private String moduleTypeName;

    @NotNull(message = "Process Type is required")
    private ProcessType processType;

    @NotNull(message = "Recon Type is required")
    private ReconType reconType;

    private Boolean varianceCheck = true;
    private Boolean hasSourceBalance = true;
    private Boolean hasDestBalance = true;
    private Boolean autoPosting = false;
    private Boolean postingFile = false;
    private BigDecimal tolerance;
    private Integer accessFee = 0;
    private Boolean status = true;
}