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
    private Date reconDate;
    @Temporal(TemporalType.DATE)
    @Builder.Default
    private Date loadingDate = new Date();
    private String type;
    private Boolean status;
    private Integer mpesaRecords;
    private Integer autoReversals;
    private Integer matches;
    private Integer totalOutstandings;
    private Integer exceptions;
    private Integer manualRecords;
    private Integer spillOvers;
    @Builder.Default
    private String initiatedBy = initUser();
    private String summaryMessage;
    private Integer manualCompletions;
    private Integer manualMatched;
    private Integer manualVerifications;
    private Integer allRecords;
    private Date startDate;
    private Date endDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id", foreignKey = @ForeignKey(name = "fk_subsidiary"))
    private Subsidiary subsidiary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "foreignKey_gl_maintenance"))
    private GlMaintenance glMaintenance;

    private Integer commissionRecords;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "currency_id", foreignKey = @ForeignKey(name = "fk_currency"))
    private Currency currency;

    @Enumerated(EnumType.STRING)
    private ModuleType.ReconType reconType;

    private Integer paidIns;
    private Date updatedOn;
    private Integer allDebits;
    private Integer allCredits;
    private Long timeTaken;
    private Integer sourceDuplicates;
    private Integer destinationDuplicates;
    private Long retryCount = 0L;
    private String rollbackStatus = "N";
    private String rollbackInitiatedBy;
    private String rollbackCompletedBy;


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