package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.Getter;

@Getter
public class GlMaintenanceSummary {

    private final Long id;
    private final String glName;
    private final String glNumber;
    private final String statementAccountNumber;
    private final String moduleTypeName;   // flattened — no nested ModuleType object
    private final Boolean status;
    private final GlMaintenance.ApprovalStatus approvalStatus;

    public GlMaintenanceSummary(GlMaintenance gl) {
        this.id = gl.getId();
        this.glName = gl.getGlName();
        this.glNumber = gl.getGlNumber();
        this.statementAccountNumber = gl.getStatementAccountNumber();
        this.moduleTypeName = gl.getModuleType() != null ? gl.getModuleType().getModuleName() : null;
        this.status = gl.getStatus();
        this.approvalStatus = gl.getApprovalStatus();
    }
}