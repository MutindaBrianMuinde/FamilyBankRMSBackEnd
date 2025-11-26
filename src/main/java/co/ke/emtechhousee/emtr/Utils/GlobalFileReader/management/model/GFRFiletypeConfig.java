package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline;
import com.fasterxml.jackson.annotation.JsonManagedReference;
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
    @Column(insertable = false, updatable = false)
    private Long id;
    private String fileType;
    private String delimiter;
    private Integer skipLines;
    private Integer sheetIndex;
    private Integer totalColumns;
    private String amountFormat; // Add this field

    private String customDelimiter;
    private String parsingMethod; // 1. delimited, 2. fixed_width

    @OneToMany(targetEntity = GFRFileColumnConfig.class, cascade = CascadeType.ALL, fetch = FetchType.EAGER, orphanRemoval = true)
    @JoinColumn(name = "filetype_config_id", referencedColumnName = "id")
    private List<GFRFileColumnConfig> columns = new ArrayList<>();

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private GFRLineFilter lineFilter;

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private GFRTrantypeFilter trantypeFilter;

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private ReferencePipeline referencePipeline;

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private BalanceConfig balanceConfig;




}

