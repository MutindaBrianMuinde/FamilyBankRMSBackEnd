package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models.RequestStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;


public record GlobalRollbackResponseDTO(
        Long id,
        Long moduleTypeId,
        String moduleTypeName,

        List<Long> glMaintenanceId,


        List<String> glMaintenanceName,
        LocalDate startDate,

        LocalDate reconDate,


        String reason,

        String requestedBy,

        LocalDateTime createdAt,


        RequestStatus requestStatus,

        String verifiedBy,

        LocalDateTime verifiedAt,


        String verifierRemarks,


        ProcessingStatus processingStatus,

        String processedBy,

        LocalDateTime processedAt,

        String processingLog,
        Long sessionId
) {
    public static GlobalRollbackResponseDTO fromGlobalRollbackRequest(GlobalRollbackRequest globalRollbackRequest, List<String> glMaintenanceName) {

        return new GlobalRollbackResponseDTO(

                globalRollbackRequest.getId(),
globalRollbackRequest.getModuleType().getId(),
globalRollbackRequest.getModuleType().getModuleName(),
globalRollbackRequest.getModuleType().getGlMaintenances().stream().map(GlMaintenance::getId).toList(),
//                globalRollbackRequest.getGlMaintenanceId(),
                glMaintenanceName,globalRollbackRequest.getStartDate(),globalRollbackRequest.getReconDate(),globalRollbackRequest.getReason(),
                globalRollbackRequest.getRequestedBy(),globalRollbackRequest.getCreatedAt(),globalRollbackRequest.getRequestStatus(),
                globalRollbackRequest.getVerifiedBy(),globalRollbackRequest.getVerifiedAt(),globalRollbackRequest.getVerifierRemarks(),
                globalRollbackRequest.getProcessingStatus(),globalRollbackRequest.getProcessedBy(),globalRollbackRequest.getProcessedAt(),
                globalRollbackRequest.getProcessingLog(),
                globalRollbackRequest.getSessionId()
                );
    }
}