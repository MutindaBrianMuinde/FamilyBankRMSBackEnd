package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.InwardClearing;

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
import java.time.format.DateTimeFormatter;
import java.util.Date;

@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class InwardClearing implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String acqRefNumber;
    private String transType;
    private String requestCategory;
    private Double transAmount;
    private String tCurr;
    private Double settlAmount;
    private String sCurr;
    private String transDate;
    private String sourceNumber;
    private String ecMtid;
    private String ecFuncCode;
    private String ecFmtCode;
    private String reasonCd;
    private String reasonDetails;
    private String fxSettlDate;
    private String issRefNumber;
    private String postingStatus;
    private String outwardStatus;
    private String fileId;
    private String creationDate;
    private String transLevel;

    @CreationTimestamp
    private Date loadingTime;
    private LocalDateTime reconDate;
    private String type;
    String country;

    @CreationTimestamp
    private LocalDateTime postedOn;



    public String getReconDate() {
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return dateFormat.format( reconDate);
    }

    public String getPostedOn() {
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        return dateFormat.format( postedOn);
    }

}
