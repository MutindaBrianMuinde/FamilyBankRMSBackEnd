package co.ke.emtechhousee.emtr.FloatRecon.service;

import co.ke.emtechhousee.emtr.FloatRecon.dto.BranchConfigDTO;
import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import co.ke.emtechhousee.emtr.FloatRecon.repository.BranchConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class BranchConfigService {

    private final BranchConfigRepository branchConfigRepository;
    private final ModuleTypeRepo         moduleTypeRepo;
    private final SubsidiaryConfigImpl   subsidiaryConfig;

    @Transactional
    public ResponseEntity<EntityResponse<?>> save(BranchConfigDTO dto) {
        ModuleType moduleType = moduleTypeRepo.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module not found: " + dto.getModuleTypeId()));

        if (branchConfigRepository.existsByBranchNameAndModuleType_Id(dto.getBranchName(), dto.getModuleTypeId())) {
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Branch config with name '" + dto.getBranchName() + "' already exists for this module")
                    .statusCode(400).build());
        }

        BranchConfig entity = BranchConfig.builder()
                .branchName(dto.getBranchName())
                .floatCode(dto.getFloatCode())
                .superAgencyCode(dto.getSuperAgencyCode())
                .floatMpesaName(dto.getFloatMpesaName())
                .superAgencyMpesaName(dto.getSuperAgencyMpesaName())
                .extCode(dto.getExtCode())
                .extMpesaName(dto.getExtMpesaName())
                .moduleType(moduleType)
                .status(dto.getStatus() != null ? dto.getStatus() : true)
                .createdBy(subsidiaryConfig.getFullNameOrEmail())
                .build();

        branchConfigRepository.save(entity);
        log.info("Branch config saved: id={}, branch={}", entity.getId(), entity.getBranchName());

        return ResponseEntity.ok(EntityResponse.builder()
                .message("Branch configuration saved successfully")
                .statusCode(200)
                .entity(toDTO(entity))
                .build());
    }

    @Transactional
    public ResponseEntity<EntityResponse<?>> update(Long id, BranchConfigDTO dto) {
        BranchConfig entity = branchConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch config not found: " + id));

        entity.setBranchName(dto.getBranchName());
        entity.setFloatCode(dto.getFloatCode());
        entity.setSuperAgencyCode(dto.getSuperAgencyCode());
        entity.setFloatMpesaName(dto.getFloatMpesaName());
        entity.setSuperAgencyMpesaName(dto.getSuperAgencyMpesaName());
        entity.setExtCode(dto.getExtCode());
        entity.setExtMpesaName(dto.getExtMpesaName());
        if (dto.getStatus() != null) entity.setStatus(dto.getStatus());

        branchConfigRepository.save(entity);

        return ResponseEntity.ok(EntityResponse.builder()
                .message("Branch configuration updated successfully")
                .statusCode(200)
                .entity(toDTO(entity))
                .build());
    }

    @Transactional
    public ResponseEntity<EntityResponse<?>> delete(Long id) {
        BranchConfig entity = branchConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch config not found: " + id));
        branchConfigRepository.delete(entity);
        return ResponseEntity.ok(EntityResponse.builder()
                .message("Branch configuration deleted successfully")
                .statusCode(200)
                .build());
    }

    public ResponseEntity<EntityResponse<?>> getAll(Long moduleTypeId, String search, Pageable pageable) {
        Page<BranchConfig> page = branchConfigRepository.search(moduleTypeId, search, pageable);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("data",        page.getContent().stream().map(this::toDTO).toList());
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems",  page.getTotalElements());
        payload.put("totalPages",  page.getTotalPages());

        return ResponseEntity.ok(EntityResponse.builder()
                .message("Branch configurations fetched successfully")
                .statusCode(200)
                .entity(payload)
                .build());
    }

    // ── Mapper ────────────────────────────────────────────────────────────

    private BranchConfigDTO toDTO(BranchConfig e) {
        return BranchConfigDTO.builder()
                .id(e.getId())
                .branchName(e.getBranchName())
                .floatCode(e.getFloatCode())
                .superAgencyCode(e.getSuperAgencyCode())
                .floatMpesaName(e.getFloatMpesaName())
                .superAgencyMpesaName(e.getSuperAgencyMpesaName())
                .extCode(e.getExtCode())
                .extMpesaName(e.getExtMpesaName())
                .moduleTypeId(e.getModuleType().getId())
                .moduleTypeName(e.getModuleType().getModuleName())
                .status(e.getStatus())
                .createdBy(e.getCreatedBy())
                .build();
    }
}

