package co.ke.emtechhousee.emtr.Utils.Httum.dto;


import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ModuleTypeDto {

    @JsonProperty("id")
    private Long id;

    @JsonProperty("moduleName")
    private String moduleName;
}