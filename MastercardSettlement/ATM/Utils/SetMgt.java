package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils;
import lombok.*;
import javax.persistence.*;
import java.sql.Timestamp;
import java.util.Date;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity
@Table
@Builder



    public class SetMgt {
        @Id
        @GeneratedValue(strategy = GenerationType.AUTO)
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
        private  String totalBalance;
        private Boolean status;
        private Boolean isArchived = false;
        private Integer mpesaRecords;
        private Integer investigateRecords;
        private Double fx;
        private Integer autoReversedRecords;
        private Integer matchedRecords;
        private Integer exceptionRecords;
        private Integer manualRecords;
        private Integer allRecords;
        private Integer spillOversRecords;
        private Integer disputes;
        private Integer systemCompleted;
        private Integer manualCompletions;
        private String initiatedBy;
        private Integer spillOverWeb;
        private Integer finItems;
        private Integer otherItems;
        private Integer settledFloats;
        private Integer unsettledFloats;
        private  String rolebackStatus ="N";



}