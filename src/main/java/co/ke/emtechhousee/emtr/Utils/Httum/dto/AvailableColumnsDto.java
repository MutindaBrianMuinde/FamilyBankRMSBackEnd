package co.ke.emtechhousee.emtr.Utils.Httum.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AvailableColumnsDto {
    @JsonProperty("columns")
    private List<String> columns;
}
