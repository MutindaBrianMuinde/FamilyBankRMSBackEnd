package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.service;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MatchingConfigService {
    
    private final MatchingConfigRepository repository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final UserRepository userRepo;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }
    
    @Transactional
    public MatchingConfigResponseDto create(MatchingConfigRequestDto dto) {
        // Validate GL Maintenance exists and is not deleted
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "GL Maintenance not found with id: " + dto.getGlMaintenanceId()));
        
        if (glMaintenance.getDeletedBy() != null) {
            throw new ResourceNotFoundException("GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
        }
        
        // Check for duplicate name
        if (repository.existsByMatchingConfigName(dto.getMatchingConfigName())) {
            throw new DuplicateKeyException("Matching config with name '" + dto.getMatchingConfigName() + "' already exists");
        }
        
        MatchingConfig entity = new MatchingConfig();
        entity.setMatchingConfigName(dto.getMatchingConfigName());
        entity.setSourceA(MatchingConfig.ColumnRole.valueOf(dto.getSourceA().toUpperCase()));
        entity.setSourceB(MatchingConfig.ColumnRole.valueOf(dto.getSourceB().toUpperCase()));
        entity.setGlMaintenance(glMaintenance);
        entity.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
        entity.setCreatedBy(getFullNameOrEmail());
        
        MatchingConfig saved = repository.save(entity);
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
        Page<MatchingConfig> entityPage = repository.findAll(pageable);
        return entityPage.map(this::mapToDTO);
    }

    public Page<MatchingConfigResponseDto> search(String keyword, Pageable pageable) {
        Page<MatchingConfig> results = repository.search(keyword, pageable);
        return results.map(this::mapToDTO);
    }
    
    public List<MatchingConfigResponseDto> getByStatus(Boolean status) {
        return repository.findByStatus(status).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }
    
    public List<MatchingConfigResponseDto> getByGlMaintenanceId(Long glMaintenanceId) {
        // Validate GL Maintenance exists
        if (!glMaintenanceRepository.existsById(glMaintenanceId)) {
            throw new ResourceNotFoundException(
                    "GL Maintenance not found with id: " + glMaintenanceId);
        }
        
        return repository.findByGlMaintenanceId(glMaintenanceId).stream()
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
        
        // Validate GL Maintenance if changed
        if (dto.getGlMaintenanceId() != null && !entity.getGlMaintenance().getId().equals(dto.getGlMaintenanceId())) {
            GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "GL Maintenance not found with id: " + dto.getGlMaintenanceId()));
            
            if (glMaintenance.getDeletedBy() != null) {
                throw new ResourceNotFoundException(
                        "GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
            }
            
            entity.setGlMaintenance(glMaintenance);
        }
        
        if (dto.getMatchingConfigName() != null) {
            entity.setMatchingConfigName(dto.getMatchingConfigName());
        }

        if (dto.getSourceA() != null) {
            entity.setSourceA(MatchingConfig.ColumnRole.valueOf(dto.getSourceA().toUpperCase()));
        }

        if (dto.getSourceB() != null) {
            entity.setSourceB(MatchingConfig.ColumnRole.valueOf(dto.getSourceB().toUpperCase()));
        }

        if (dto.getStatus() != null) {
            entity.setStatus(dto.getStatus());
        }
        entity.setUpdatedBy(getFullNameOrEmail());
        
        MatchingConfig updated = repository.save(entity);
        return mapToDTO(updated);
    }
    
    @Transactional
    public void delete(Long id) {
        MatchingConfig entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));
        
        if (entity.getDeletedBy() != null) {
            throw new ResourceNotFoundException("Matching config with id " + id + " has already been deleted");
        }
        
        // Soft delete
        entity.setDeletedBy(getFullNameOrEmail());
        entity.setUpdatedAt(LocalDateTime.now());
        repository.save(entity);
    }
    

    private MatchingConfigResponseDto mapToDTO(MatchingConfig entity) {
        MatchingConfigResponseDto dto = new MatchingConfigResponseDto();
        dto.setId(entity.getId());
        dto.setMatchingConfigName(entity.getMatchingConfigName());
        dto.setSourceA(entity.getSourceA().name());
        dto.setSourceB(entity.getSourceB().name());
        dto.setGlMaintenanceId(entity.getGlMaintenance().getId());
        dto.setGlMaintenanceName(entity.getGlMaintenance().getGlName());
        dto.setGlNumber(entity.getGlMaintenance().getGlNumber());
        return dto;
    }

}