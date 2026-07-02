package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Date;
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class MastersetIssuing implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String acqRefNumber;
    private String transType;
    private String requestCategory;
    private String targetNumber;
    private Double transAmount;
    private String tCurr;
    private String transDetails;
    private String mcc;
    private Double settlAmount;
    private String sCurr;
    private String authCode;
    private String postingDate;
    private String transDate;
    private String sourceNumber;
    private String ecMtid;
    private String ecFuncCode;
    private String ecFmtCode;
    private String transCountry;
    private String reasonCd;
    private String docInd;
    private String reasonDetails;
    private String fxSettlDate;
    private String issRefNumber;
    private String retRefNumber;
    private String targetBinId;
    private String postingStatus;
    private String outwardStatus;
    private String fileId;
    private String batchId;
    private String creationDate;
    private String transLevel;
    private Double amount;
    private Double amount1;
    @CreationTimestamp
    private Date loadingTime;
    private LocalDateTime reconDate;
    private String type;
    String country;
    private String explanation;

    @CreationTimestamp
    private LocalDateTime postedOn;
}
