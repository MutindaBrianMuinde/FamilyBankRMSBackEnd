package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AttributeType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// API Attribute Response
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiAttributeResponse {

    private Long id;
    @Sanitize
    private String attributeName;
    @Sanitize
    private String attributeValue;
    private AttributeType type;
    private Long sourceLocationId;
}
