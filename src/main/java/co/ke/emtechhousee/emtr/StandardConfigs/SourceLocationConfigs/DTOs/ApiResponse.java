package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

// Generic API Response
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {

    private String message;
    private Integer status;
    private T data;
}
