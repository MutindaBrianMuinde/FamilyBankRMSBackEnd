package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gfr_columns_config")
@Data
@NoArgsConstructor
public class GFRFileColumnConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String colName;
    private Integer colIndex;
    private String header;
    private String format;
    private Boolean mandatory;
    private String type;

    //fixed width
    private Integer startPosition;
    private Integer endPosition;

    @Column(columnDefinition = "VARCHAR(255) DEFAULT NULL")
    private String advancedType;

    @Column(columnDefinition = "TEXT DEFAULT NULL")
    private String regexPattern;

    @Column(columnDefinition = "INTEGER DEFAULT NULL")
    private Integer regexGroup;

    // Bridge extraction fields — reference columns by their configured colName, not position
    @Column(columnDefinition = "VARCHAR(255) DEFAULT NULL")
    private String bridgeColumnName;

    @Column(columnDefinition = "VARCHAR(255) DEFAULT NULL")
    private String comparisonSourceColumnName;

    @Column(columnDefinition = "VARCHAR(255) DEFAULT NULL")
    private String comparisonBridgeColumnName;

    // XML parsing fields
    private String xmlPath;  // e.g., "Amt" or "BkTxCd.Prtry.Cd" or "Amount@currency"
    private String extractionType;  // 'element', 'attribute', or 'mixed'
    private String attributeName;  // for attribute extraction (deprecated - use xmlPath with @ syntax)
    private String defaultValue;  // fallback value if extraction fails

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filetype_config_id", nullable = false)
    @JsonBackReference("filetypeConfig-columns")
    private GFRFiletypeConfig filetypeConfig;
}
