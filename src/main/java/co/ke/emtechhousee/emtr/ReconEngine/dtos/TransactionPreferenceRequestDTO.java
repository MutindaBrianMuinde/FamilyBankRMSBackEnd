package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.models.TransactionPreference;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record TransactionPreferenceRequestDTO(
//        @Hidden
        Long id,
//        @NotNull(message = "Email cannot be null")
//        @Email(message = "Enter a valid email")
//        String email,
        @NotNull(message = "Module type Id cannot be null")
        Long moduleTypeId,
        String statusClassificationName,
        List<String> columnPreference
) {
    public static TransactionPreference fromTPdtoToEntitity(TransactionPreferenceRequestDTO transactionPreferenceRequestDTO) {
        return TransactionPreference.builder()
//                .email(transactionPreferenceRequestDTO.email())
                .moduleTypeId(transactionPreferenceRequestDTO.moduleTypeId())
                .statusClassificationName(transactionPreferenceRequestDTO.statusClassificationName())
                .columnPreference(getColumnPreferenceToEntity(transactionPreferenceRequestDTO.columnPreference))
                .build();

    }
    public static TransactionPreferenceRequestDTO fromEntitityToDTO(TransactionPreference transactionPreference) {
        return new TransactionPreferenceRequestDTO(
                transactionPreference.getId(),
//                transactionPreference.getEmail(),
                transactionPreference.getModuleTypeId(),
                transactionPreference.getStatusClassificationName(),
                getColumnPreferenceToResponse(transactionPreference.getColumnPreference())
        );
    }
    private static List<String> getColumnPreferenceToResponse(String columnPreference) {
        return List.of(columnPreference.split(","));
    }
    public static String getColumnPreferenceToEntity(List<String> columnPreference) {
        return String.join(",", columnPreference);
    }
}
