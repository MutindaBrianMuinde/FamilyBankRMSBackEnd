package co.ke.emtechhousee.emtr.Audit.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;


@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditFieldChange {
    private String field;
    private Object before;
    private Object after;
}
