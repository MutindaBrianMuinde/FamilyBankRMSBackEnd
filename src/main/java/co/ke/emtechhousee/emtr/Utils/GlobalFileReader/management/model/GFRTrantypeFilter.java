package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "gfr_trantype_filters")
@Data
@NoArgsConstructor
public class GFRTrantypeFilter {
    @Id
    private Long id;
    @Column(nullable = false)
    private String tranTypeIdentifier; // 1. amount_columns, 2.column, 3.contains, 4.starts_with, 5.ends_with, 6.regex
    private String tranTypeIdentifierValue;
    private String staticTranType;
    private String colName;
    private String debitIdentifier;
    private String creditIdentifier;

    // Array-based identifiers for multiple debit/credit identifier values
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "gfr_trantype_debit_identifiers", joinColumns = @JoinColumn(name = "trantype_filter_id"))
    @Column(name = "identifier")
    private List<String> debitIdentifiers = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "gfr_trantype_credit_identifiers", joinColumns = @JoinColumn(name = "trantype_filter_id"))
    @Column(name = "identifier")
    private List<String> creditIdentifiers = new ArrayList<>();

    // Negative amount handling
    @Column(name = "has_negative_amounts")
    private Boolean hasNegativeAmounts = false;

    @Column(name = "negative_amount_handling", length = 30)
    private String negativeAmountHandling = "ignore"; // ignore, invert_type, negatives_as_debit, negatives_as_credit

    // Unmatched transaction type fallback
    @Column(name = "unmatched_tran_type", length = 10)
    private String unmatchedTranType = "unknown"; // unknown, debit, credit

    // Per-side identification methods (allows debit and credit to use different matching strategies)
    @Column(name = "debit_identifier_method", length = 20)
    private String debitIdentifierMethod; // column, contains, starts_with, ends_with, regex (null = use tranTypeIdentifier)

    @Column(name = "credit_identifier_method", length = 20)
    private String creditIdentifierMethod; // column, contains, starts_with, ends_with, regex (null = use tranTypeIdentifier)

    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    @JsonBackReference("filetypeConfig-trantypeFilter")
    private GFRFiletypeConfig filetypeConfig;
}
