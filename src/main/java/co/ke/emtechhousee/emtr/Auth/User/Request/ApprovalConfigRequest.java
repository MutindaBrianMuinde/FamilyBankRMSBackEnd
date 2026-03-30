package co.ke.emtechhousee.emtr.Auth.User.Request;

import co.ke.emtechhousee.emtr.Auth.User.drafts.UpdateRecordsType;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;

public record ApprovalConfigRequest(
        Long entityId,
        ApprovalStatus approvalStatus,
        String remarks,
        String userEmail,
        UpdateRecordsType updateRecordsType
) {
}
