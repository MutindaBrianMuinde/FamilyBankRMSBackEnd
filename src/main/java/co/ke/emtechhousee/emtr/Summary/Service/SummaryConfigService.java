package co.ke.emtechhousee.emtr.Summary.Service;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigCreateRequest;
import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import co.ke.emtechhousee.emtr.Summary.Repository.SummaryConfigRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryConfigService {

    private final SummaryConfigRepository summaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    @Transactional
    public SummaryConfig create(SummaryConfigCreateRequest request) {

        ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

        SummaryConfig config = SummaryConfig.builder()
                .moduleType(moduleType)
                .summaryComputationTree(
                        toJson(request.getSummaryComputationTree())
                )
                .isActive(true)
                .createdBy(userService.getFullNameOrEmail())
                .createdAt(new Date())
                .build();

        return summaryConfigRepo.save(config);
    }

    private String toJson(Object tree) {
        try {
            return objectMapper.writeValueAsString(tree);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize summary computation tree", e);
        }
    }
}

