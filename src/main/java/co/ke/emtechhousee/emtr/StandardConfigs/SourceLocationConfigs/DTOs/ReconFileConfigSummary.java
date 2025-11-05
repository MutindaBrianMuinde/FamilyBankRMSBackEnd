package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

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
    private String fileName;
    private String code;
    private String reconType;
}
