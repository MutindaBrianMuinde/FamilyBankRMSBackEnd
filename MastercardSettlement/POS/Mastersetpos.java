package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.POS;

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
public class Mastersetpos implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String acqRefNumber;
//    private String amndDate;
//    private String sourceCode;
//    private String sourceChannel;
//    private String targetChannel;
//    private String isAuthorization;
    private String requestCategory;
    private String transType;
//    private String sourceRegNum;
    private String retRefNumber;
//    private String acqRefNumber;
//    private String targetMemberId;
    private String targetNumber;
//    private String sourceMemberId;
    private String sourceNumber;
    private String authCode;
    private String transCountry;
//    private String transCity;
    private String transDetails;
    private String transDate;
    private Double transAmount;
    private  String mcc;
    private String transCurr;
//    private String sicCode;
    private String settlCurr;
    private Double settlAmount;
    private String postingDate;
    private String postingStatus;
    private String outwardStatus;
//    private String returnCode;
//    private String psRefNumber;
//    private String targetCountry;
    @CreationTimestamp
    private Date loadingTime;
    private LocalDateTime reconDate;
    private String type;
   private String country;
    private String explanation;
//
    @CreationTimestamp
    private LocalDateTime postedOn;
    private  String ecMtid;
    private  String ecFuncCode;
    private  String ecTmtCode;
    private  String reasonCd;
    private  String docInd;
    private  String reasonDetails;
    private  String fxSettleDate;
    private  String issRefNumber;
    private  String targetBinId;
    private  String fileId;
    private  String batchId;
    private  String creationDate;
    private  String transLeve;

}