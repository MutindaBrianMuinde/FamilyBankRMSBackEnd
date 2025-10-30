package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
public class AuditTrail {
    @Id
    @GeneratedValue
    @JsonIgnore
    private UUID sn;
    private Timestamp timestamp  = new Timestamp(System.currentTimeMillis());
    private String device;
    private String module;
    private String ipAddress;
    @Lob
    private String activity;
    private String userEmail;
}
