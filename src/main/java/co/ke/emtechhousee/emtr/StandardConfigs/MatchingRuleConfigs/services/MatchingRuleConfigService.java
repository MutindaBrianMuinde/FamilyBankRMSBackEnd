package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import static co.ke.emtechhousee.emtr.AuthenticationModule.Security.UserRequestContext.getCurrentUser;


@Service
@RequiredArgsConstructor
public class MatchingRuleConfigService {
    
    private final MatchingRuleConfigRepository repository;
    private final MatchingConfigRepository matchingConfigRepository;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }
    
    // @Transactional
    // public MatchingRuleConfigResponseDto create(MatchingRuleConfigRequestDto dto) {
    //     // Validate Matching Config exists and is not deleted
    //     // MatchingConfig matchingConfig = matchingConfigRepository.findById(dto.getMatchingConfigId())
    //     //         .orElseThrow(() -> new ResourceNotFoundException(
    //     //                 "Matching Config not found with id: " + dto.getMatchingConfigId()));
        
    //     if (matchingConfig.getDeletedBy() != null) {
    //         throw new ResourceNotFoundException(
    //                 "Matching Config with id " + dto.getMatchingConfigId() + " has been deleted");
    //     }
        
    //     // Check for duplicate name
    //     if (repository.existsByMatchingRuleName(dto.getMatchingRuleName())) {
    //         throw new DuplicateKeyException("Matching rule config with name '" + dto.getMatchingRuleName() + "' already exists");
    //     }
        
    //     MatchingRuleConfig entity = new MatchingRuleConfig();
    //     entity.setMatchingConfig(matchingConfig);
    //     entity.setMatchingRuleName(dto.getMatchingRuleName());
    //     entity.setSourceColumns(dto.getSourceColumns());
    //     entity.setDestinationColumns(dto.getDestinationColumns());
    //     entity.setSourceColumnsTranType(dto.getSourceColumnsTranType());
    //     entity.setDestinationColumnsTranType(dto.getDestinationColumnsTranType());
    //     entity.setTolerance(dto.getTolerance());
    //     entity.setPriority(dto.getPriority());
    //     entity.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
    //     entity.setCreatedBy(getFullNameOrEmail());
        
    //     MatchingRuleConfig saved = repository.save(entity);

    //     audit.log("Matching Rule Configs ", AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("Creating Matching Rule Configs " , dto), "Created By " + getFullNameOrEmail());


    //     return mapToDTO(saved);
    // }
    
    public MatchingRuleConfigResponseDto getById(Long id) {
        MatchingRuleConfig entity = repository.findByIdAndNotDeleted(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching rule config not found with id: " + id));
        return mapToDTO(entity);
    }
    
    public Page<MatchingRuleConfigResponseDto> getAllMatchingRuleConfigs(Pageable pageable) {
        Page<MatchingRuleConfig> entityPage = repository.findByDeletedByIsNull(pageable);
        return entityPage.map(this::mapToDTO);
    }
    
    public Page<MatchingRuleConfigResponseDto> search(String keyword, Pageable pageable) {
        Page<MatchingRuleConfig> results = repository.search(keyword, pageable);
        return results.map(this::mapToDTO);
    }
    
    public List<MatchingRuleConfigResponseDto> getByStatus(Boolean status) {
        return repository.findByStatus(status).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }
    
    public List<MatchingRuleConfigResponseDto> getByMatchingConfigId(Long matchingConfigId) {
        // Validate Matching Config exists
        if (!matchingConfigRepository.existsById(matchingConfigId)) {
            throw new ResourceNotFoundException(
                    "Matching Config not found with id: " + matchingConfigId);
        }
        
        return repository.findByMatchingConfigId(matchingConfigId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }
    
    public List<MatchingRuleConfigResponseDto> getByMatchingConfigIdOrderedByPriority(Long matchingConfigId) {
        // Validate Matching Config exists
        if (!matchingConfigRepository.existsById(matchingConfigId)) {
            throw new ResourceNotFoundException(
                    "Matching Config not found with id: " + matchingConfigId);
        }
        
        return repository.findByMatchingConfigIdOrderByPriorityAsc(matchingConfigId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }
    
    // @Transactional
    // public MatchingRuleConfigResponseDto update(Long id, MatchingRuleConfigRequestDto dto) {
    //     MatchingRuleConfig entity = repository.findByIdAndNotDeleted(id)
    //             .orElseThrow(() -> new ResourceNotFoundException("Matching rule config not found with id: " + id));
        
    //     // Validate Matching Config if changed
    //     if (dto.getMatchingConfigId() != null && !entity.getMatchingConfig().getId().equals(dto.getMatchingConfigId())) {
    //         MatchingConfig matchingConfig = matchingConfigRepository.findById(dto.getMatchingConfigId())
    //                 .orElseThrow(() -> new ResourceNotFoundException(
    //                         "Matching Config not found with id: " + dto.getMatchingConfigId()));
            
    //         if (matchingConfig.getDeletedBy() != null) {
    //             throw new ResourceNotFoundException(
    //                     "Matching Config with id " + dto.getMatchingConfigId() + " has been deleted");
    //         }
            
    //         entity.setMatchingConfig(matchingConfig);
    //     }
        
    //     if (dto.getMatchingRuleName() != null) {
    //         entity.setMatchingRuleName(dto.getMatchingRuleName());
    //     }
    //     if (dto.getSourceColumns() != null) {
    //         entity.setSourceColumns(dto.getSourceColumns());
    //     }
    //     if (dto.getDestinationColumns() != null) {
    //         entity.setDestinationColumns(dto.getDestinationColumns());
    //     }
    //     if (dto.getSourceColumnsTranType() != null) {
    //         entity.setSourceColumnsTranType(dto.getSourceColumnsTranType());
    //     }
    //     if (dto.getDestinationColumnsTranType() != null) {
    //         entity.setDestinationColumnsTranType(dto.getDestinationColumnsTranType());
    //     }
    //     if (dto.getTolerance() != null) {
    //         entity.setTolerance(dto.getTolerance());
    //     }
    //     if (dto.getPriority() != null) {
    //         entity.setPriority(dto.getPriority());
    //     }
    //     if (dto.getStatus() != null) {
    //         entity.setStatus(dto.getStatus());
    //     }
    //     entity.setUpdatedBy(getFullNameOrEmail());
        
    //     MatchingRuleConfig updated = repository.save(entity);
    //     audit.log("Matching Configs ", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, Map.of("Updating Matching Rule Configs with id: " + id + " to: " , dto), "Updated By " + getFullNameOrEmail());

    //     return mapToDTO(updated);
    // }
    
    @Transactional
    public void delete(Long id) {
        MatchingRuleConfig entity = repository.findByIdAndNotDeleted(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching rule config not found with id: " + id));

        if (entity.getDeletedBy() != null) {
            throw new ResourceNotFoundException("Matching rule config with id " + id + " has already been deleted");
        }
        
        // Soft delete
        entity.setStatus(false);
        entity.setDeletedBy(getFullNameOrEmail());
        entity.setUpdatedAt(LocalDateTime.now());
        audit.log("Matching Configs ", AuditEventType.DELETE, AuditEventStatus.SUCCESS, Map.of("Deleting matching config with ID " , id), "Deleted By:  " + getFullNameOrEmail());


        repository.save(entity);
    }
    
    private MatchingRuleConfigResponseDto mapToDTO(MatchingRuleConfig entity) {
        MatchingRuleConfigResponseDto dto = new MatchingRuleConfigResponseDto();
        dto.setId(entity.getId());
        dto.setMatchingRuleName(entity.getMatchingRuleName());
        dto.setSourceColumn(entity.getSourceColumn());
        dto.setDestinationColumn(entity.getDestinationColumn());
        dto.setOperator(entity.getOperator());
        dto.setGroup(entity.getPairGroup());
        dto.setValue(entity.getValue());
        dto.setTolerance(entity.getTolerance());
        dto.setPriority(entity.getPriority());
        dto.setStatus(entity.getStatus());
        return dto;
    }

}