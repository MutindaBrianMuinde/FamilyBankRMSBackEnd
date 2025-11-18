package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gfr_line_filters")
@Data
@NoArgsConstructor
public class GFRLineFilter {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private String lineIdentifierType; // 1. starts_with, 2.ends_with, 3.contains, 4., 5.regex, 6.all
    private String lineIdentifierValue;
    private Integer skipHeaderLines;
    private Integer skipFooterLines;

    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    @JsonIgnore
    private GFRFiletypeConfig filetypeConfig;
}
