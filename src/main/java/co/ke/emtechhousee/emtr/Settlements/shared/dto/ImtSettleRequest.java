package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for the IMT settlement endpoint.
 * Drives both MoneyGram and Western Union settlement runs.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImtSettleRequest {

    /**
     * ID of the {@code GlMaintenance} record that owns this IMT settlement GL.
     * Used to resolve both {@code GlMaintenance} and its associated {@code ModuleType}.
     */
    private Long glMaintenanceId;

    /**
     * Settlement / recon date in {@code yyyy-MM-dd} format (e.g. {@code "2026-03-09"}).
     */
    private String reconDate;

    /**
     * Output directory for generated XLSX reports (trailing slash required).
     * Defaults to the service constant when null or blank.
     */
    private String reportDir;
}
