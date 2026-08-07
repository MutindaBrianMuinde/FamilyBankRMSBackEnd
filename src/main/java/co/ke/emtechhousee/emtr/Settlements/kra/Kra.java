package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.enums.KraType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Builder
public class Kra {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String serialNumber;

    private String taxObligation;

    private String taxCode;

    private String cbkAccount;

    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private KraType kraType;

    private Date postingDate;

    private Date startDate;


    private String  description;

    private Long glId;


}
