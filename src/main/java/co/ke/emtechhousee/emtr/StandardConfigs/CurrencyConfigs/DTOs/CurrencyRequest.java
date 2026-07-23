package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;




@Data
@NoArgsConstructor
public class CurrencyRequest {
    @NotBlank(message = "Currency name is required")
    @Size(max = 100, message = "Currency name must not exceed 100 characters")
    private String currencyName;

    @NotBlank(message = "Currency code is required")
    @Size(max = 3, message = "Currency name must not exceed 3 characters")
    private String currencyCode;

    private Boolean status = true;
}

