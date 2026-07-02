package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Invoice;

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
public class Mastersetinvoice implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private LocalDateTime reconDate;
    private  String reconCycle;
    private  String imputSource;
    private String fileRefId;
    private  Double OriginatedAmount;
    private  String OriginatedAmountDetails;
    private  Double receivedAmount;
    private  String receivedAmountDetails;
    private  Double netAmount;
    private String netAmountDetails;
    private  String type;
    @CreationTimestamp
    private Date loadingTime;
    private LocalDateTime date;
}
