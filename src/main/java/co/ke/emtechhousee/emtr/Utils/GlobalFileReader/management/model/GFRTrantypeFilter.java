package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gfr_trantype_filters")
@Data
@NoArgsConstructor
public class GFRTrantypeFilter {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String identifier; // 1. amount_columns, 2.column, 3.contains, 4.starts_with, 5.ends_with, 6.regex
    private String identifierValue;
    private Integer colName;
    private String debitIdentifier;
    private String creditIdentifier;

    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    private GFRFiletypeConfig filetypeConfig;
}
