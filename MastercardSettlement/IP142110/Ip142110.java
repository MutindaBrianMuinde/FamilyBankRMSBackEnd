package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.IP142110;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import javax.persistence.*;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Data
public class Ip142110 implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String proCode;
    private Double transAmount;
    private String transAmountDetails;
    private String transCurrencyCode;
    private Double reconAmount;
    private String reconAmountDetails;
    private String reconCurrencyCode;
    private String transDestination;
    private String fowrInst;
    private String rcvgInst;
    private  String feecollNo;
    private  String cardPgm;
    private String primAcc;
    private  String memberId;
    private  String mystatus;
    private Double amount;

    @CreationTimestamp
    private Date postedOn;
    @Column(nullable = false)
    private LocalDateTime reconDate;


    public String getReconDate() {
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return dateFormat.format(reconDate);
    }


}
