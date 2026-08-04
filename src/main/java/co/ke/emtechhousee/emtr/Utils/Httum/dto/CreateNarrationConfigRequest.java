package co.ke.emtechhousee.emtr.Utils.Httum.dto;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class CreateNarrationConfigRequest {
    @NotNull(message = "Module Type ID is required")
    private Long moduleTypeId;

    @NotNull(message = "Source Type is required")
    private HttumConfig.SourceAccountType sourceType;

    @NotNull(message = "Customer Account Column is required")
    private String customerAccountColumn;

    @Valid
    @NotNull(message = "At least one GL entry configuration is required")
    private List<CreateGlEntryConfigRequest> glEntryConfigs;
}
