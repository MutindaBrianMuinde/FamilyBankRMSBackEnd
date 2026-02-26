package co.ke.emtechhousee.emtr.Utils.Httum.Model;


import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@DynamicUpdate
@Entity
public class TransactionHeader implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private Long id;
    private String rrn;
    private String reconType;
    private String status;
    private Date reconDate;
    private BigDecimal amount;
    private String enteredBy;
    private Date enteredDate;
    private String rejectedReason;
    private Date verifiedDate;
    private String verifiedBy;
    private Date postedDate;
    private String postedBy;
    private Date tranDate;
    private String refTranId = null;
    private String tranId;
    private String errorCode;
    private String errorDescription;
    private String bankId;
    private Integer retries=0;
    private  String account;
   
    @OneToMany(targetEntity = TransactionParticular.class, cascade = CascadeType.ALL)
    @JoinColumn(name = "headerFK", referencedColumnName = "rrn")
    private List<TransactionParticular> particulars;
}