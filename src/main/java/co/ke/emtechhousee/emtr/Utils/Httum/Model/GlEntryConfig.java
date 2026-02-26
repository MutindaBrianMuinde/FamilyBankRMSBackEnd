package co.ke.emtechhousee.emtr.Utils.Httum.Model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@ToString(exclude = "httumConfig")
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "gl_entry_config")
public class GlEntryConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "httum_config_id", nullable = false, foreignKey = @ForeignKey(name = "fk_gl_entry_httum_config"))
    private HttumConfig httumConfig;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false)
    private EntryType entryType; // DEBIT or CREDIT

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private HttumConfig.AccountType accountType; // CORE or CUSTOMER

    @Column(name = "entry_order", nullable = false)
    private Integer entryOrder; // Order of entries (1, 2, 3, etc.)

    // Narration Configuration
    @OneToOne(mappedBy = "glEntryConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private NarrationConfig narrationConfig;

    // Amount Configuration
    @Enumerated(EnumType.STRING)
    @Column(name = "amount_source", nullable = false)
    private AmountSource amountSource = AmountSource.MAIN_AMOUNT;

    @Column(name = "percentage_value", precision = 5, scale = 2)
    private BigDecimal percentageValue; // Used when amountSource is PERCENTAGE

    @Column(name = "fixed_amount", precision = 19, scale = 2)
    private BigDecimal fixedAmount; // Used when amountSource is FIXED

    @Column(name = "amount_column")
    private String amountColumn; // Column name to use when amountSource is COLUMN

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    private Double rate = 1.0;
    private String instrumentNo;


    public enum EntryType {
        DEBIT,
        CREDIT
    }

    public enum AmountSource {
        MAIN_AMOUNT,    // Use the main transaction amount
        PERCENTAGE,     // Calculate as percentage of main amount
        FIXED,          // Use a fixed amount
        COLUMN          // Get amount from a specific column
    }

    // Validation
    @PrePersist
    @PreUpdate
    private void validate() {
        if (amountSource == AmountSource.PERCENTAGE && percentageValue == null) {
            throw new IllegalStateException("Percentage value is required when amount source is PERCENTAGE");
        }
        if (amountSource == AmountSource.FIXED && fixedAmount == null) {
            throw new IllegalStateException("Fixed amount is required when amount source is FIXED");
        }
        if (amountSource == AmountSource.COLUMN && (amountColumn == null || amountColumn.trim().isEmpty())) {
            throw new IllegalStateException("Amount column is required when amount source is COLUMN");
        }
        if (percentageValue != null && (percentageValue.compareTo(BigDecimal.ZERO) <= 0 || percentageValue.compareTo(new BigDecimal("100")) > 0)) {
            throw new IllegalStateException("Percentage value must be between 0 and 100");
        }
    }
}



