package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// Recon File Config Summary
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconFileConfigSummary {

    private Long id;
    @Sanitize
    private String fileName;
    @Sanitize
    private String fileType;
    @Sanitize
    private String sourceType;

    private Boolean hasDateFormat;

    private GlMaintenanceSummary glMaintenance;
}
