package co.ke.emtechhousee.emtr.Utils.ReconMgt;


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
    private Integer totalFetchedRecords;
    @Lob
    private String atmFetchedIds; //stores the ids of matched ATMs as a comma separated string
    @Lob
    private String atmsNotFetched; //atms that were not fetched in a comma separated string
    private String type;
    private String mgtType;
    private Boolean status;

    private Boolean isArchived = false;
    private Integer mpesaRecords;
    private Integer investigateRecords;
    private Integer eBankingRecords;
    private Integer autoReversedRecords;
    private Integer matchedRecords;
    private Integer exceptionRecords;
    private Integer manualRecords;
    private Integer spillOversRecords;
    private Integer autoLienRecords;
    private Integer finItems;
    private Integer otherItems;
    @Builder.Default
    private String initiatedBy = initUser();
    private Integer settledFloats;
    private Integer unsettledFloats;
    private Integer spillOverWeb;
    private String progress;
    private Integer floats;
    private Integer manualCompletions;
    private Integer manualValidations;
    private Integer manualVerifications;
    private Integer allRecords;
    private Date startDate;
    private Date endDate;
    private Integer disputes;
    private String subsidiary;
    private Integer commissionRecords;

    private String glNumber;
    private String currency;
    private Integer charges;
    private Integer failedRecords;
    private Integer processedRecords;

    private Integer refund;
    private Integer customerReversal;
    private Integer autoReversal;

    private Integer systemCompleted;

    @Temporal(TemporalType.TIMESTAMP)
    private Date completionTime;

    private Date updatedOn;
    private Integer autoReversalAnomalyRecords;
    private Integer rtgsRecords;

    private Integer allDebits;
    private Integer allCredits;

    @Temporal(TemporalType.TIMESTAMP)
    private Date timeStarted;

    private String timeTaken;
    private Integer floatRecords;
    private Integer foreignMatchedRecords;

    private Integer finacleDuplicates;
    private Integer thirdPartyDuplicates;
    private Integer retryCount;
    private Integer manualRev;
    private Integer otherTransactions;

    private String select_currency;

    private String session;
    private Integer reconCount;
    private String rolebackStatus = "N";
    private String rollebackInitiatedBy;
    private String rollebackCompletedBy;
    private Integer interCompanyData;
    private Integer agentTranData;

    private static String initUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null) {
            return authentication.getName();
        }
        return null;
    }

    @PrePersist
    @PreUpdate
    private void calculateTimeTaken() {
        if (this.timeStarted != null && this.completionTime != null) {
            long timeDifferenceMillis = completionTime.getTime() - timeStarted.getTime();
            long minutes = (timeDifferenceMillis / (1000 * 60)) % 60;
            long seconds = (timeDifferenceMillis / 1000) % 60;
            this.timeTaken = minutes + " minutes " + seconds + " seconds";
        }
    }

}