package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReferencePipelineRequest {
    private Long id;
    private String name;
    private String description;
    private String globalFallback;
    private String createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String updatedBy;
    List<ReferenceRuleRequest> rules;
}
