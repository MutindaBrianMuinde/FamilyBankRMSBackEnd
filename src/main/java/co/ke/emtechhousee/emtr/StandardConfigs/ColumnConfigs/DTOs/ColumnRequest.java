package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ColumnRequest {
    @Sanitize
    @NotBlank(message = "Column name is required")
    @Size(max = 255, message = "Column name must not exceed 255 characters")
    private String columnName;
    @Sanitize
    @Size(max = 255, message = "Header name must not exceed 255 characters")
    private String headerName;
    @Sanitize
    @Size(max = 50, message = "Data type must not exceed 50 characters")
    private String dataType;

    private Boolean status;
}
