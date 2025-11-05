package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.AttributeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// API Attribute Request
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiAttributeRequest {

    @NotBlank(message = "Attribute name is required")
    private String attributeName;

    @NotBlank(message = "Attribute value is required")
    private String attributeValue;

    @NotNull(message = "Attribute type is required")
    private AttributeType type;
}
