package co.ke.emtechhousee.emtr.Summary.Service;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigCreateRequest;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigResponseDTO;
import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import co.ke.emtechhousee.emtr.Summary.Repository.SummaryConfigRepository;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryConfigService {

    private final SummaryConfigRepository summaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    @Transactional
    public ResponseEntity<EntityResponse<?>> create(SummaryConfigCreateRequest request) {
        try {
            ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

            SummaryConfig config = SummaryConfig.builder()
                    .moduleType(moduleType)
                    .summaryComputationTree(toJson(request.getSummaryComputationTree()))
                    .isActive(true)
                    .createdBy(userService.getFullNameOrEmail())
                    .createdAt(new Date())
                    .build();

            SummaryConfig saved = summaryConfigRepo.save(config);

            EntityResponse<SummaryConfig> response = EntityResponse.<SummaryConfig>builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration created successfully")
                    .build();

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Error creating summary configuration", e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to create summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();

            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }


    private String toJson(Object tree) {
        try {
            return objectMapper.writeValueAsString(tree);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize summary computation tree", e);
        }
    }

    // get all summary configs
    public ResponseEntity<EntityResponse<?>> getAll() {
        try {
            List<SummaryConfigResponseDTO> configs = summaryConfigRepo.findAll().stream().map(this::toResponse).toList();

            EntityResponse<?> response = EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configurations retrieved successfully")
                    .entity(configs)
                    .build();

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Error retrieving summary configurations", e);

            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to retrieve summary configurations")
                    .entity(null)
                    .build();

            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorResponse);
        }
    }


    public SummaryConfigResponseDTO toResponse(SummaryConfig config) {

        SummaryConfigResponseDTO dto = new SummaryConfigResponseDTO();
        dto.setId(config.getId());
        dto.setModuleTypeId(config.getModuleType().getId());
        dto.setIsActive(config.getIsActive());
        dto.setCreatedBy(config.getCreatedBy());
        dto.setCreatedAt(config.getCreatedAt());
        dto.setUpdatedBy(config.getUpdatedBy());
        dto.setUpdatedAt(config.getUpdatedAt());

        try {
            dto.setSummaryComputationTree(
                    objectMapper.readValue(config.getSummaryComputationTree(), Object.class)
            );
        } catch (Exception e) {
            throw new RuntimeException("Invalid computation tree JSON", e);
        }

        return dto;
    }
}

