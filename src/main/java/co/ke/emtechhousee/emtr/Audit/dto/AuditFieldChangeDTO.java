package co.ke.emtechhousee.emtr.Audit.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Mirrors the frontend AuditFieldChange interface exactly.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditFieldChangeDTO {
    private String field;
    private Object before;
    private Object after;
}
