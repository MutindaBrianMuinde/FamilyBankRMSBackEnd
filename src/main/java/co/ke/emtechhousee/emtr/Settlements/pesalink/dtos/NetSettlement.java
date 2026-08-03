package co.ke.emtechhousee.emtr.Settlements.pesalink.dtos;


import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
public class NetSettlement {
    private BigDecimal netFigure;
    private String type;
    private BigDecimal absoluteAmount;
    private String remarks;
    private GlMaintenance glMaintenance;

}
