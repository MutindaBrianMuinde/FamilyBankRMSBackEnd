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
    private String type; // skip_header, skip_footer, starts_with, ends_with, contains, not_contains, equals, not_equals, matches, not_matches, is_empty, not_empty, length_greater, length_less
    private String value;
    private Boolean enabled;
    private Integer priority;
    private String regexFlags; // i, m, s, etc. for regex operations
    private Integer captureGroup; // For regex matches - which capture group to extract
}
