package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MatchingConfigService {

    private final MatchingConfigRepository repository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Transactional
    public MatchingConfigResponseDto create(MatchingConfigRequestDto dto) {
        // Validate Module Type exists and is not deleted
        ModuleType moduleType = moduleTypeRepo.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Module Type not found with id: " + dto.getModuleTypeId()));
        if (moduleType.getDeletedBy() != null) {
            throw new ResourceNotFoundException("Module Type with id " + dto.getModuleTypeId() + " has been deleted");
        }

        // Check for duplicate name and module type
        if (repository.existsByMatchingConfigNameAndModuleTypeId(dto.getMatchingConfigName(), dto.getModuleTypeId())) {
            throw new DuplicateKeyException("Matching config with name '" + dto.getMatchingConfigName() +
                    "' already exists for module type with id '" + dto.getModuleTypeId() + "'");
        }

        MatchingConfig entity = new MatchingConfig();
        entity.setMatchingConfigName(dto.getMatchingConfigName());
        entity.setModuleType(moduleType);
        entity.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
        entity.setCreatedBy(getFullNameOrEmail());

        MatchingConfig saved = repository.save(entity);
        audit.log("Matching Configs ", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                Map.of("Creating Matching Configs " , dto), "Created By " + getFullNameOrEmail());

        return mapToDTO(saved);
    }

    public MatchingConfigResponseDto getById(Long id) {
        MatchingConfig entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));
        if (entity.getDeletedBy() != null) {
            throw new ResourceNotFoundException("Matching config with id " + id + " has been deleted");
        }
        return mapToDTO(entity);
    }

    public Page<MatchingConfigResponseDto> getAllMatchingConfigs(Pageable pageable) {
        Page<MatchingConfig> entityPage = repository.findByDeletedByIsNull(pageable);
        return entityPage.map(this::mapToDTO);
    }

    public Page<MatchingConfigResponseDto> search(String keyword, Pageable pageable) {
        Page<MatchingConfig> results = repository.search(keyword, pageable);
        audit.log("Matching Configs ", AuditEventType.READ, AuditEventStatus.SUCCESS,
                Map.of("Searching matching configs " , keyword), "Searced By " + getFullNameOrEmail());
        return results.map(this::mapToDTO);
    }

    public List<MatchingConfigResponseDto> getByStatus(Boolean status) {
        return repository.findByStatus(status).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    public List<MatchingConfigResponseDto> getByModuleTypeId(Long moduleTypeId) {
        // Validate Module Type exists
        if (!moduleTypeRepo.existsById(moduleTypeId)) {
            throw new ResourceNotFoundException(
                    "Module Type not found with id: " + moduleTypeId);
        }
        return repository.findByModuleTypeId(moduleTypeId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Transactional
    public MatchingConfigResponseDto update(Long id, MatchingConfigRequestDto dto) {
        MatchingConfig entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));
        if (entity.getDeletedBy() != null) {
            throw new ResourceNotFoundException("Matching config with id " + id + " has been deleted");
        }

        Long moduleTypeId = entity.getModuleType().getId();

        // Validate Module Type if changed
        if (dto.getModuleTypeId() != null && !entity.getModuleType().getId().equals(dto.getModuleTypeId())) {
            ModuleType moduleType = moduleTypeRepo.findById(dto.getModuleTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Module Type not found with id: " + dto.getModuleTypeId()));
            if (moduleType.getDeletedBy() != null) {
                throw new ResourceNotFoundException(
                        "Module Type with id " + dto.getModuleTypeId() + " has been deleted");
            }
            entity.setModuleType(moduleType);
            moduleTypeId = dto.getModuleTypeId();
        }

        if (dto.getMatchingConfigName() != null && !dto.getMatchingConfigName().equals(entity.getMatchingConfigName())) {
            // Check for duplicate name and module type
            if (repository.existsByMatchingConfigNameAndModuleTypeId(dto.getMatchingConfigName(), moduleTypeId)) {
                throw new DuplicateKeyException("Matching config with name '" + dto.getMatchingConfigName() +
                        "' already exists for module type with id '" + moduleTypeId + "'");
            }
            entity.setMatchingConfigName(dto.getMatchingConfigName());
        }

        if (dto.getStatus() != null) {
            entity.setStatus(dto.getStatus());
        }

        entity.setUpdatedBy(getFullNameOrEmail());

        audit.log("Matching Configs ", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                Map.of("Updating Matching Configs with id: " + id + " to: " , dto), "Updated By " + getFullNameOrEmail());

        MatchingConfig updated = repository.save(entity);
        return mapToDTO(updated);
    }

    @Transactional
    public void delete(Long id) {
        MatchingConfig entity = repository.findByIdAndNotDeleted(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));
        if (entity.getDeletedBy() != null) {
            throw new ResourceNotFoundException("Matching config with id " + id + " has already been deleted");
        }

        // Soft delete
        entity.setStatus(false);
        entity.setDeletedBy(getFullNameOrEmail());
        entity.setUpdatedAt(LocalDateTime.now());

        audit.log("Matching Configs ", AuditEventType.DELETE, AuditEventStatus.SUCCESS,
                Map.of("Deleting matching config with ID " , id), "Deleted By: " + getFullNameOrEmail());

        repository.save(entity);
    }

    private MatchingConfigResponseDto mapToDTO(MatchingConfig entity) {
        MatchingConfigResponseDto dto = new MatchingConfigResponseDto();
        dto.setId(entity.getId());
        dto.setMatchingConfigName(entity.getMatchingConfigName());
        dto.setModuleTypeId(entity.getModuleType().getId());
        dto.setModuleName(entity.getModuleType().getModuleName());
        dto.setStatus(entity.getStatus());
        return dto;
    }
}