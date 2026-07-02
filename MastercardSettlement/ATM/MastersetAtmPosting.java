package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM;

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
public class MastersetAtmPosting implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String numberApproved;
    private String description;
    private String numberDenials;
    private String amount;
    private String interchangeAmount;
    private String financial;
    private String based;
    private String nonFin;
    private String nonBill;
    private String currency;
    private Long processorId;
    private String settlementIca;

    @CreationTimestamp
    private Date postedOn;
    @Column(nullable = false)
    private LocalDateTime reconDate;


    public String getReconDate() {
        DateTimeFormatter dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        return dateFormat.format(reconDate);
    }


}