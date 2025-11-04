package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// Request DTO
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CurrencyRequest {

    @NotBlank(message = "Currency name is required")
    @Size(max = 100, message = "Currency name must not exceed 100 characters")
    private String currencyName;

    private Boolean status;
}

