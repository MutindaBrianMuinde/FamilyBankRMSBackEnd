package co.ke.emtechhousee.emtr.Audit.dto;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.Instant;

@Data
public class AuditEventFilterRequest {

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant from;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant to;

    private AuditCategory category;
    private AuditSeverity severity;
    private AuditStatus status;

    private String actor;
    private String resource;

    private int page = 0;
    private int size = 15;
    private String sortBy = "timestamp";
    private String direction = "desc";
}
