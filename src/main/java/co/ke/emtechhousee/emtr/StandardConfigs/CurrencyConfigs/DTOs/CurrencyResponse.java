package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CurrencyResponse {

    private Long id;
    @Sanitize
    private String currencyName;
    private Boolean status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    @Sanitize
    private String createdBy;
    @Sanitize
    private String updatedBy;
}
