package co.ke.emtechhousee.emtr.globaldraft;

import lombok.NonNull;

public record DraftRequest(
        @NonNull Long entityId,
        @NonNull UpdateRecordsType updateRecordsType,
        @NonNull Object entity
) {
}
