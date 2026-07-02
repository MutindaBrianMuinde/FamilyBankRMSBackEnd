package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;
import javax.persistence.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.io.Serializable;

/**
 * Unified Report Line Configuration - minimal fields used by report generation and posting writer.
 * API uses GlConfigDto for input; this entity stores the configuration.
 */
@Entity
@Table(name = "mc_report_line_config")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@JsonIgnoreProperties(ignoreUnknown = true)
public class ReportLineConfig implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Identity
    @Column(nullable = false, unique = true)
    private String lineCode;

    private String displayName;

    // GL & Posting
    @Column(name = "gl_number", length = 50)
    private String glNumber;

    @Column(name = "posting_gl", length = 50)
    private String postingGl;

    @Lob
    @Column(name = "local_amount_sql")
    @JsonIgnore
    private String localAmountSql;

    @Column(name = "calculate_rate")
    private Boolean calculateRate = false;

    @Column(name = "country_code", length = 10)
    private String countryCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "country_code", referencedColumnName = "code", insertable = false, updatable = false)
    @JsonIgnore
    private Country country;

    @Column(name = "currency_code")
    private String currencyCode;

    @Column(name = "local_currency_code")
    private String localCurrencyCode;

    @Column(name = "international_currency_code")
    private String internationalCurrencyCode;

    @Column(name = "has_local_currency")
    private Boolean hasLocalCurrency = false;

    @Column(name = "has_international_currency")
    private Boolean hasInternationalCurrency = false;

    private String postingNarrationPattern;

    // Query execution (direct SQL or template) - internal, not exposed
    @Lob
    @Column(name = "sql_query")
    @JsonIgnore
    private String sqlQuery;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "query_template_id")
    @JsonIgnore
    private McQueryTemplate queryTemplate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "local_query_template_id")
    @JsonIgnore
    private McQueryTemplate localQueryTemplate;

    // Entry & display
    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type")
    private EntryType entryType;

    @Enumerated(EnumType.STRING)
    private ReportLineType lineType;

    private Integer displayOrder;

    @Column(name = "show_in_report")
    private Boolean showInReport = true;

    private Boolean active = true;

    @Column(length = 500)
    private String groupName;

    // Used for calculation formulas - internal
    @Column(length = 2000)
    @JsonIgnore
    private String calculationFormula;

    // Used for absolute value calculation
    @Column(name = "absolute_value")
    @JsonIgnore
    private Boolean absoluteValue = true;

    // Helper: get effective SQL (prefers template-generated SQL) - internal use only
    @JsonIgnore
    public String getEffectiveSqlQuery() {
        if (queryTemplate != null && queryTemplate.getGeneratedSql() != null) {
            return queryTemplate.getGeneratedSql();
        }
        return sqlQuery;
    }

    @JsonIgnore
    public String getEffectiveLocalAmountSql() {
        if (localQueryTemplate != null && localQueryTemplate.getGeneratedSql() != null) {
            return localQueryTemplate.getGeneratedSql();
        }
        return localAmountSql;
    }

    // Enums
    public enum ReportLineType {
        AMOUNT, TOTAL, VARIANCE, HEADER, SEPARATOR, CALCULATED
    }

    public enum EntryType {
        DEBIT, CREDIT
    }
}
