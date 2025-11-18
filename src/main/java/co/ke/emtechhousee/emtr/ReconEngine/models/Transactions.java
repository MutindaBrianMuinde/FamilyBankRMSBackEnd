package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.annotation.CreatedBy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

@Entity
@RequiredArgsConstructor
@Table(name = "transactions")
@Data
public class Transactions {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String rrn;
    private BigDecimal tranAmount;
    private BigDecimal debitAmount;
    private BigDecimal creditAmount;
    private BigDecimal feeAmount;
    private String tranType;
    private String tranId;
    private Date tranDate;
    private Date valueDate;
    private Date reconDate;
    private Date matchDate;
    private String tranRemarks;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_gl_maintenance"), nullable = false)
    private GlMaintenance glMaintenance;
    private String reconType;
    private String side;
    private String sourceAccount;
    private String destinationAccount;
    private String phoneNumber;
    private String cardNumber;
    @Enumerated(EnumType.STRING)
    private Status status;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String description;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnA;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnB;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnC;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnD;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnE;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnF;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnG;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnH;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnI;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnJ;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnK;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnL;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnM;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnN;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnO;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnP;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnQ;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnR;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnS;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnT;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnU;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnV;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnW;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnX;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnY;
    @Lob
    @Column(columnDefinition = "TEXT")
    private String columnZ;
    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;
    @CreatedBy
    private String createdBy;
    private String updatedBy;

}
