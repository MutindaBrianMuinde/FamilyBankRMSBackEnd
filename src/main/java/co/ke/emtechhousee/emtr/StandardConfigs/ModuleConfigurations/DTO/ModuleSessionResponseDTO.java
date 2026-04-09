package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class ModuleSessionResponseDTO {
    private Long id;
    private String sessionName;
    private Integer sessionOrder;

    public ModuleSessionResponseDTO(Long id, String sessionName) {
    }
}
