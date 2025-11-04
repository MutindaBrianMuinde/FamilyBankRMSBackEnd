package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ColumnResponse {

    private Long id;
    @Sanitize
    private String columnName;
    @Sanitize
    private String headerName;
    @Sanitize
    private String dataType;
    private Boolean status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @Sanitize
    private String createdBy;
    @Sanitize
    private String updatedBy;
}
