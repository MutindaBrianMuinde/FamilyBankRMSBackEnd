package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filetype_config_id", nullable = false)
    @JsonIgnore
    private GFRFiletypeConfig filetypeConfig;
}
