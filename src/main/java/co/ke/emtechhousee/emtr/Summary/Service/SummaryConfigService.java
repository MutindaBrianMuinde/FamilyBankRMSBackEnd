package co.ke.emtechhousee.emtr.Summary.Service;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigCreateRequest;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigResponseDTO;
import co.ke.emtechhousee.emtr.Summary.DTO.SummaryConfigUpdateRequest;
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

            summaryConfigRepo.save(config);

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

    @Transactional
    public ResponseEntity<EntityResponse<?>> updateConfig(SummaryConfigUpdateRequest request) {
        try {
            SummaryConfig config = summaryConfigRepo.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Summary config not found"));

            if (request.getModuleTypeId() != null) {
                ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                        .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));
                config.setModuleType(moduleType);
            }

            if (request.getSummaryComputationTree() != null) {
                config.setSummaryComputationTree(toJson(request.getSummaryComputationTree()));
            }

            if (request.getIsActive() != null) {
                config.setIsActive(request.getIsActive());
            }

            config.setUpdatedBy(userService.getFullNameOrEmail());
            config.setUpdatedAt(new Date());

            SummaryConfig updated = summaryConfigRepo.save(config);

            EntityResponse<SummaryConfig> response = EntityResponse.<SummaryConfig>builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration updated successfully")
                    .entity(updated)
                    .build();

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error updating summary configuration", e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to update summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    @Transactional
    public ResponseEntity<EntityResponse<?>> deleteConfig(Long id) {
        try {
            SummaryConfig config = summaryConfigRepo.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Summary config not found"));

            summaryConfigRepo.delete(config);

            EntityResponse<Object> response = EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration deleted successfully")
                    .entity(null)
                    .build();

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error deleting summary configuration", e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to delete summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    public ResponseEntity<EntityResponse<?>> getById(Long id) {
        try {
            SummaryConfig config = summaryConfigRepo.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Summary config not found"));

            SummaryConfigResponseDTO dto = toResponse(config);

            EntityResponse<?> response = EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Summary configuration retrieved successfully")
                    .entity(dto)
                    .build();

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Error retrieving summary configuration", e);
            EntityResponse<Object> errorResponse = EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Failed to retrieve summary configuration: " + e.getMessage())
                    .entity(null)
                    .build();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }
}
