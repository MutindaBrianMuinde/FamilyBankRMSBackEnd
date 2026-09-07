package co.ke.emtechhousee.emtr.FloatRecon.service;

import co.ke.emtechhousee.emtr.FloatRecon.dto.BranchConfigDTO;
import co.ke.emtechhousee.emtr.FloatRecon.dto.BranchExtEntryDTO;
import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import co.ke.emtechhousee.emtr.FloatRecon.model.BranchExtEntry;
import co.ke.emtechhousee.emtr.FloatRecon.repository.BranchConfigRepository;
import co.ke.emtechhousee.emtr.FloatRecon.util.BranchNameNormaliser;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

        String normalisedName = BranchNameNormaliser.normalise(dto.getBranchName());

        // Check for duplicate by branchCode (primary key for new structure)
        if (dto.getBranchCode() != null && 
            branchConfigRepository.findByBranchCodeAndModuleType_Id(dto.getBranchCode(), dto.getModuleTypeId()).isPresent()) {
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Branch config with code '" + dto.getBranchCode() + "' already exists for this module")
                    .statusCode(400).build());
        }

        // Also check by name for backwards compatibility
        if (branchConfigRepository.existsByBranchNameAndModuleType_Id(normalisedName, dto.getModuleTypeId())) {
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .message("Branch config with name '" + normalisedName + "' already exists for this module")
                    .statusCode(400).build());
        }

        BranchConfig entity = BranchConfig.builder()
                .branchCode(dto.getBranchCode())
                .branchName(normalisedName)
                .floatCode(dto.getFloatCode())
                .superAgencyCode(dto.getSuperAgencyCode())
                .floatMpesaName(dto.getFloatMpesaName())
                .superAgencyMpesaName(dto.getSuperAgencyMpesaName())
                .floatExtEntries(toExtEntities(dto.getFloatExtEntries()))
                .superAgencyExtEntries(toExtEntities(dto.getSuperAgencyExtEntries()))
                .moduleType(moduleType)
                .status(dto.getStatus() != null ? dto.getStatus() : true)
                .createdBy(subsidiaryConfig.getFullNameOrEmail())
                .build();

        branchConfigRepository.save(entity);
        log.info("Branch config saved: id={}, branchCode={}, branch={}", entity.getId(), entity.getBranchCode(), entity.getBranchName());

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

        entity.setBranchCode(dto.getBranchCode());
        entity.setBranchName(BranchNameNormaliser.normalise(dto.getBranchName()));
        entity.setFloatCode(dto.getFloatCode());
        entity.setSuperAgencyCode(dto.getSuperAgencyCode());
        entity.setFloatMpesaName(dto.getFloatMpesaName());
        entity.setSuperAgencyMpesaName(dto.getSuperAgencyMpesaName());

        // Replace ext lists (clear + re-add so JPA handles orphan removal correctly)
        entity.getFloatExtEntries().clear();
        entity.getFloatExtEntries().addAll(toExtEntities(dto.getFloatExtEntries()));
        entity.getSuperAgencyExtEntries().clear();
        entity.getSuperAgencyExtEntries().addAll(toExtEntities(dto.getSuperAgencyExtEntries()));

        if (dto.getStatus() != null) entity.setStatus(dto.getStatus());
        entity.setUpdatedBy(subsidiaryConfig.getFullNameOrEmail());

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

    @Transactional
    public ResponseEntity<EntityResponse<?>> getAll(Long moduleTypeId, String search, Pageable pageable) {
        // Normalize search string
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim().toLowerCase();

        Page<BranchConfig> page = branchConfigRepository.search(moduleTypeId, normalizedSearch, pageable);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("data", page.getContent().stream().map(this::toDTO).toList());
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems", page.getTotalElements());
        payload.put("totalPages", page.getTotalPages());

        return ResponseEntity.ok(EntityResponse.builder()
                .message("Branch configurations fetched successfully")
                .statusCode(200)
                .entity(payload)
                .build());
    }

    @Transactional(readOnly = true)
    public ResponseEntity<EntityResponse<?>> getById(Long id) {
        BranchConfig entity = branchConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch config not found: " + id));

        return ResponseEntity.ok(EntityResponse.builder()
                .message("Branch configuration fetched successfully")
                .statusCode(200)
                .entity(toDTO(entity))
                .build());
    }

    // ── Mappers ───────────────────────────────────────────────────────────

    private BranchConfigDTO toDTO(BranchConfig e) {
        return BranchConfigDTO.builder()
                .id(e.getId())
                .branchCode(e.getBranchCode())
                .branchName(e.getBranchName())
                .floatCode(e.getFloatCode())
                .superAgencyCode(e.getSuperAgencyCode())
                .floatMpesaName(e.getFloatMpesaName())
                .superAgencyMpesaName(e.getSuperAgencyMpesaName())
                .floatExtEntries(toExtDTOs(e.getFloatExtEntries()))
                .superAgencyExtEntries(toExtDTOs(e.getSuperAgencyExtEntries()))
                .moduleTypeId(e.getModuleType().getId())
                .moduleTypeName(e.getModuleType().getModuleName())
                .status(e.getStatus())
                .createdBy(e.getCreatedBy())
                .createdAt(e.getCreatedAt())
                .updatedAt(e.getUpdatedAt())
                .updatedBy(e.getUpdatedBy())
                .build();
    }

    private Set<BranchExtEntry> toExtEntities(List<BranchExtEntryDTO> dtos) {
        if (dtos == null) return new HashSet<>();
        return dtos.stream()
                .filter(d -> d.getExtCode() != null && !d.getExtCode().isBlank())
                .map(d -> BranchExtEntry.builder()
                        .extCode(d.getExtCode().trim())
                        .extMpesaName(d.getExtMpesaName())
                        .build())
                .collect(java.util.stream.Collectors.toCollection(HashSet::new));
    }

    private List<BranchExtEntryDTO> toExtDTOs(Set<BranchExtEntry> entities) {
        if (entities == null) return new ArrayList<>();
        return entities.stream()
                .map(e -> BranchExtEntryDTO.builder()
                        .extCode(e.getExtCode())
                        .extMpesaName(e.getExtMpesaName())
                        .build())
                .toList();
    }
}
