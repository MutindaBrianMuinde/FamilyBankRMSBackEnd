package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gfr_line_filter_rules")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineFilterRule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false, length = 50)
    private String type; // skip_header, skip_footer, starts_with, ends_with, contains, not_contains, equals, not_equals, matches, not_matches, is_empty, not_empty, length_greater, length_less
    
    @Column(length = 500)
    private String value;
    
    @Column(nullable = false)
    private Boolean enabled = true;
    
    @Column(nullable = false)
    private Integer priority = 0;
    
    @Column(name = "regex_flags", length = 20)
    private String regexFlags; // i, m, s, etc. for regex operations
    
    @Column(name = "capture_group")
    private Integer captureGroup = 0; // For regex matches - which capture group to extract
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filetype_config_id")
    @JsonIgnore
    private GFRFiletypeConfig filetypeConfig;
}
