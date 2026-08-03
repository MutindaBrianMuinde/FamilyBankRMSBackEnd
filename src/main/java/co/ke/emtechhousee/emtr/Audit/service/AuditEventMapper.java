package co.ke.emtechhousee.emtr.Audit.service;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventResponseDTO;
import co.ke.emtechhousee.emtr.Audit.dto.AuditFieldChangeDTO;
import co.ke.emtechhousee.emtr.Audit.model.AuditEvent;
import co.ke.emtechhousee.emtr.Audit.model.AuditFieldChange;

import java.util.List;

public class AuditEventMapper {

    private AuditEventMapper() {}

    public static AuditEventResponseDTO toDTO(AuditEvent e) {
        return AuditEventResponseDTO.builder()
                .id(e.getId())
                .timestamp(e.getTimestamp())
                .category(e.getCategory())
                .severity(e.getSeverity())
                .status(e.getStatus())
                .eventType(e.getEventType())
                .activity(e.getActivity())
                .userEmail(e.getUserEmail())
                .actorRole(e.getActorRole())
                .resource(e.getResource())
                .resourceId(e.getResourceId())
                .resourceName(e.getResourceName())
                .ipAddress(e.getIpAddress())
                .deviceId(e.getDeviceId())
                .changes(mapChanges(e.getChangesAsList()))
                .metadata(e.getMetadata())
                .build();
    }

    private static List<AuditFieldChangeDTO> mapChanges(List<AuditFieldChange> src) {
        if (src == null) return null;
        return src.stream()
                .map(c -> AuditFieldChangeDTO.builder()
                        .field(c.getField())
                        .before(c.getBefore())
                        .after(c.getAfter())
                        .build())
                .toList();
    }
}
