package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Date;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity
@Table
@Builder
@ToString
public class ReconMgt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Temporal(TemporalType.DATE)
    private Long aging;
    @Builder.Default
    private String initiatedBy = initUser();
    private Date reconDate;
    private Boolean status;
    private Long moduleTypeId;
    @Temporal(TemporalType.TIMESTAMP)
    private Date startTime;
    @Temporal(TemporalType.TIMESTAMP)
    private Date endTime;
    @Temporal(TemporalType.TIMESTAMP)
    private Date processingTime;
    private Integer manualMatched;
    //TODO: Remove this field
    private String type;
    // TODO: Remove this field
    @ManyToOne
    private GlMaintenance glMaintenance;
    private Integer totalMatches;
    private Integer totalUnmatches;
    private String summaryMessage;
    private Long retryCount = 0L;
    private String glAccount;
    private ModuleType.ProcessType processType;
    @Temporal(TemporalType.DATE)
    private Date startDate;
    @Temporal(TemporalType.DATE)
    private Date endDate;


    private static String initUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null) {
            return authentication.getName();
        }
        return null;
    }

    @PrePersist
    public void prePersist() {
        if(retryCount == null) {
            retryCount = 0L;
        }
    }


}