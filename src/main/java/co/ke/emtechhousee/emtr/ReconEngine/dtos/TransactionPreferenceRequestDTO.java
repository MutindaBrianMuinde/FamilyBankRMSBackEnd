package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.TransactionPreference;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record TransactionPreferenceRequestDTO(
        @Hidden
        Long id,
        @NotNull(message = "Email cannot be null")
        @Email(message = "Enter a valid email")
        String email,
        String statusClassificationId,
        List<String> columnPreference
) {
    public static TransactionPreference fromTPdtoToEntitity(TransactionPreferenceRequestDTO transactionPreferenceRequestDTO) {
        return TransactionPreference.builder()
                .email(transactionPreferenceRequestDTO.email())
                .statusClassificationId(transactionPreferenceRequestDTO.statusClassificationId())
                .columnPreference(getColumnPreferenceToEntity(transactionPreferenceRequestDTO.columnPreference))
                .build();

    }
    public static TransactionPreferenceRequestDTO fromEntitityToDTO(TransactionPreference transactionPreference) {
        return new TransactionPreferenceRequestDTO(
                transactionPreference.getId(),
                transactionPreference.getEmail(),
                transactionPreference.getStatusClassificationId(),
                getColumnPreferenceToResponse(transactionPreference.getColumnPreference())
        );
    }
    private static List<String> getColumnPreferenceToResponse(String columnPreference) {
        return List.of(columnPreference.split(","));
    }
    private static String getColumnPreferenceToEntity(List<String> columnPreference) {
        return String.join(",", columnPreference);
    }
}
