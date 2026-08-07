package co.ke.emtechhousee.emtr.Utils.Httum.Model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.io.Serializable;
import java.math.BigDecimal;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@DynamicUpdate
@EqualsAndHashCode(of = {"id"})
@Entity
public class TransactionParticular implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private Long id;
    private String forAcid;
    private String accCurrency;
    private String solId;
    private String tranType;
    private BigDecimal amount;
    private String narration;
    private  String valueDate;
    private String sourceCode;
    private String uploadStat;
    private String ccyCd;
    private String txnCode;
    private String instrumentNo;
    @Column(name = "headerFK")
    private String headerFK;
}
