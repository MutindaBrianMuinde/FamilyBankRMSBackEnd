package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {
    @Sanitize
    private String message;
    private Integer status;
    private T data;
}
