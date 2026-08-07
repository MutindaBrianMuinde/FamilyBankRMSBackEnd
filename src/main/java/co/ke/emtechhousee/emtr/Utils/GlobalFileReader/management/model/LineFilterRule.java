package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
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

    @Builder.Default
    @Column(nullable = false)
    private Boolean enabled = true;

    @Builder.Default
    @Column(nullable = false)
    private Integer priority = 0;
    
    @Column(name = "regex_flags", length = 20)
    private String regexFlags; // i, m, s, etc. for regex operations

    @Builder.Default
    @Column(name = "capture_group")
    private Integer captureGroup = 0; // For regex matches - which capture group to extract

    @Builder.Default
    // Advanced filtering fields
    @Column(name = "apply_to", length = 20)
    private String applyTo = "entire_line"; // 'entire_line' | 'column'
    
    @Column(name = "column_index")
    private Integer columnIndex; // Zero-based column position when applyTo='column'

    @Builder.Default
    @Column(name = "negate")
    private Boolean negate = false; // Invert the match result
    
    @Column(name = "logic_operator", length = 10)
    private String logicOperator = "AND"; // 'AND' | 'OR' - how to combine with next filter
    
    @Column(name = "group_id", length = 50)
    private String groupId; // For grouping filters (future use)
    
    @Column(name = "group_logic", length = 10)
    private String groupLogic; // 'AND' | 'OR' - logic within group (future use)
    
    @Column(name = "action", length = 10)
    private String action = "INCLUDE"; // 'INCLUDE' | 'EXCLUDE' - what to do when filter matches
    
    @Column(name = "case_sensitive")
    private Boolean caseSensitive = true; // Case-sensitive text matching
    
    @Column(name = "description", length = 500)
    private String description; // Human-readable documentation
    
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filetype_config_id")
    @JsonBackReference("filetypeConfig-lineFilters")
    private GFRFiletypeConfig filetypeConfig;
}
