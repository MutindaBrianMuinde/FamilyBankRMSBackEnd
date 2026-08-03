package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LineFilterRuleRequest {
    private Long id;
    private String type; // skip_header, skip_footer, starts_with, ends_with, contains, equals, matches, is_empty, length_greater, length_less, length_equals
    private String value;
    private Boolean enabled;
    private Integer priority;
    private String regexFlags; // i, m, s, etc. for regex operations
    private Integer captureGroup; // For regex matches - which capture group to extract
    
    // Advanced filtering fields
    private String applyTo; // 'entire_line' | 'column'
    private Integer columnIndex; // Zero-based column position when applyTo='column'
    private Boolean negate; // Invert the match result
    private String logicOperator; // 'AND' | 'OR' - how to combine with next filter
    private String groupId; // For grouping filters (future use)
    private String groupLogic; // 'AND' | 'OR' - logic within group (future use)
    private String action; // 'INCLUDE' | 'EXCLUDE' - what to do when filter matches
    private Boolean caseSensitive; // Case-sensitive text matching
    private String description; // Human-readable documentation
}
