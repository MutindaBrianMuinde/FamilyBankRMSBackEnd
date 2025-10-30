package co.ke.emtechhousee.emtr.Utils.GLBalances.Model;


import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import jakarta.persistence.*;
import java.io.Serializable;
import java.util.Date;

@ToString
@Data
@Entity
@AllArgsConstructor
@NoArgsConstructor
@DynamicUpdate
@EqualsAndHashCode(of = {"id"})
@Table(name = "gl_balance", uniqueConstraints = {@UniqueConstraint(columnNames = {"glAccount", "reconDate"})})
public class GLBalance implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String reconType;
    private String mgtType;
    private String glAccount;
    private String glDescription;
    private String currency;
    private String currencyType;
    private String telcomUg;
    private String telcomRw;
    private String telcomSs;
    private String telcomSsUsd;
    private String telcomUgUsd;
    private String telcomRwUsd;
    private String telcomTz;
    private String telcomTzUsd;
    private String country;
    private String telcom;
    private Double openingBalance;
    private Double matchedAmount;
    private Double manualAmount;
    private Double exceptionsAmount;
    private Double otherItemsAmount;
    private Double totalAmount;
    private Double credited;
    private Double finItemsAmount;
    private Double closingBalance;
    private Double spilloverAmount;
    private Double autoReversedAmount;
    private Double difference;
    private Double c2bfloat;
    private Double c2bdisputes;
    private Double balance;
    private Boolean done;
    private Double rejects;
    private Double failed;
    private Double variance;
    private Double thirdPartyClosingBalances;
    private Double autoLienAmount;
    @Temporal(TemporalType.DATE)
    private Date reconDate;
    @Temporal(TemporalType.DATE)
    private Date createdDate;
    private Double totalCredit;
    private Double totalDebit;
    private String sourceAccount;
    private Double interCompanyAmount;
    private Double agentTranAmount;
    private Double autoReversalAmount;
    private Double manualReversedAmount;
    private Double finacleExceptionsAmount;
    private Double thirdPartyExceptionsAmount;
    private Double totalPaidIn;

    private Double thirdPartySpilloverAmount;
    private Double finFloatAmount;
    private Double thirdPartyFloatAmount;
    private Double chargesAmount;
    private Double paidInAmount;
    private String status;
    private Integer reconCount;

}
