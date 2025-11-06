package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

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