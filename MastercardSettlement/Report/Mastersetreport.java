package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report;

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
public class Mastersetreport implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String transFunc;
    private Integer counts;
    private Double reconAmount;
    private String reconAmountDetails;
    private String reconCurrencyCode;
    private Double transFee;
    private String transFeeDetails;
    private String transFeeCurrencyCode;
    private String memberId;
    private String fileId;
    private String telcom;
    private  String country;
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
