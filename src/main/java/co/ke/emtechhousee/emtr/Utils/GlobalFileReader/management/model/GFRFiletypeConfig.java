package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "gfr_filetypes_config")
@Data
@NoArgsConstructor
public class GFRFiletypeConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String fileType;
    private String delimiter;
    private Integer skipLines;
    private Integer sheetIndex;
    private Integer totalColumns;
    private String amountFormat; // Add this field

    @OneToMany(targetEntity = GFRFileColumnConfig.class, cascade = CascadeType.ALL, fetch = FetchType.EAGER, orphanRemoval = true)
    @JoinColumn(name = "filetype_config_id", referencedColumnName = "id", nullable = false)
    private List<GFRFileColumnConfig> columns = new ArrayList<>();
}

