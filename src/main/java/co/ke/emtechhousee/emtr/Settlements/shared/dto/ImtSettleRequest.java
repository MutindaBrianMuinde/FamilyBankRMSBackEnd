package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;


@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImtSettleRequest {
    private Long glMaintenanceId;

    // Settlement / recon date in {@code yyyy-MM-dd} format (e.g. {@code "2026-03-09"}).
    private String reconDate;
}
