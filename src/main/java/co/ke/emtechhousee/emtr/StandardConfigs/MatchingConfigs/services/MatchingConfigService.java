package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigCreateRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigUpdateRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.*;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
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

    // @Transactional
    // public MatchingConfigResponseDto create(MatchingConfigRequestDto dto) {
    //     // Validate Module Type exists and is not deleted
    //     ModuleType moduleType = moduleTypeRepo.findById(dto.getModuleTypeId())
    //             .orElseThrow(() -> new ResourceNotFoundException(
    //                     "Module Type not found with id: " + dto.getModuleTypeId()));
    //     if (moduleType.getDeletedBy() != null) {
    //         throw new ResourceNotFoundException("Module Type with id " + dto.getModuleTypeId() + " has been deleted");
    //     }

    //     // Check for duplicate name and module type
    //     if (repository.existsByMatchingConfigNameAndModuleTypeId(dto.getMatchingConfigName(), dto.getModuleTypeId())) {
    //         throw new DuplicateKeyException("Matching config with name '" + dto.getMatchingConfigName() +
    //                 "' already exists for module type with id '" + dto.getModuleTypeId() + "'");
    //     }

    //     MatchingConfig entity = new MatchingConfig();
    //     entity.setMatchingConfigName(dto.getMatchingConfigName());
    //     entity.setModuleType(moduleType);
    //     entity.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
    //     entity.setCreatedBy(getFullNameOrEmail());

    //     MatchingConfig saved = repository.save(entity);
    //     audit.log("Matching Configs ", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
    //             Map.of("Creating Matching Configs " , dto), "Created By " + getFullNameOrEmail());

    //     return mapToDTO(saved);
    // }

    @Transactional
    public MatchingConfig create(MatchingConfigCreateRequest request) {

        // 1. Prevent duplicates
        if (repository.existsByMatchingConfigNameAndModuleTypeId(request.getMatchingConfigName(), request.getModuleTypeId())) {
            throw new DuplicateKeyException("Matching config already exists for this module type");
        }

        // 2. Fetch module type
        ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

        // 3. Create parent
        MatchingConfig matchingConfig = new MatchingConfig();
        matchingConfig.setMatchingConfigName(request.getMatchingConfigName());
        matchingConfig.setModuleType(moduleType);
        matchingConfig.setCreatedBy(getFullNameOrEmail());

        // 4. Attach rules
        if (request.getRules() != null) {
            request.getRules().forEach(ruleDto -> {
                MatchingRuleConfig rule = new MatchingRuleConfig();
                rule.setMatchingConfig(matchingConfig);
                rule.setMatchingRuleName(ruleDto.getMatchingRuleName());
                rule.setSourceColumn(ruleDto.getSourceColumn());
                rule.setDestinationColumn(ruleDto.getDestinationColumn());
                rule.setOperator(ruleDto.getOperator());
                rule.setValue(ruleDto.getValue());
                rule.setPairGroup(ruleDto.getGroup());
                rule.setTolerance(ruleDto.getTolerance());
                rule.setPriority(ruleDto.getPriority());
                rule.setCreatedBy(getFullNameOrEmail());

                matchingConfig.getMatchingRuleConfigs().add(rule);
            });
        }

        // 5. Attach pair identifiers
        if (request.getPairIdentifiers() != null) {
            request.getPairIdentifiers().forEach(pairDto -> {
                TransactionPairIdentifier pair = new TransactionPairIdentifier();
                pair.setMatchingConfig(matchingConfig);
                pair.setOperator(pairDto.getOperator());
                pair.setSourceColumn(pairDto.getSourceColumn());
                pair.setDestinationColumn(pairDto.getDestinationColumn());
                pair.setValue(pairDto.getValue());
                pair.setPairGroup(pairDto.getGroup());
                pair.setCreatedBy(getFullNameOrEmail());

                matchingConfig.getTransactionPairIdentifiers().add(pair);
            });
        }

        // 6. Save ONCE
        return repository.save(matchingConfig);
    }

    // public MatchingConfigResponseDto getById(Long id) {
    //     MatchingConfig entity = repository.findById(id)
    //             .orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));
    //     if (entity.getDeletedBy() != null) {
    //         throw new ResourceNotFoundException("Matching config with id " + id + " has been deleted");
    //     }
    //     return mapToDTO(entity);
    // }


    @Transactional(readOnly = true)
    public MatchingConfigResponseDto getById(Long id) {

        MatchingConfig config = repository.findWithChildrenById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found"));

        return mapToResponse(config);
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

    // @Transactional
    // public MatchingConfigResponseDto update(Long id, MatchingConfigRequestDto dto) {
    //     MatchingConfig entity = repository.findById(id)
    //             .orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));
    //     if (entity.getDeletedBy() != null) {
    //         throw new ResourceNotFoundException("Matching config with id " + id + " has been deleted");
    //     }

    //     Long moduleTypeId = entity.getModuleType().getId();

    //     // Validate Module Type if changed
    //     if (dto.getModuleTypeId() != null && !entity.getModuleType().getId().equals(dto.getModuleTypeId())) {
    //         ModuleType moduleType = moduleTypeRepo.findById(dto.getModuleTypeId())
    //                 .orElseThrow(() -> new ResourceNotFoundException(
    //                         "Module Type not found with id: " + dto.getModuleTypeId()));
    //         if (moduleType.getDeletedBy() != null) {
    //             throw new ResourceNotFoundException(
    //                     "Module Type with id " + dto.getModuleTypeId() + " has been deleted");
    //         }
    //         entity.setModuleType(moduleType);
    //         moduleTypeId = dto.getModuleTypeId();
    //     }

    //     if (dto.getMatchingConfigName() != null && !dto.getMatchingConfigName().equals(entity.getMatchingConfigName())) {
    //         // Check for duplicate name and module type
    //         if (repository.existsByMatchingConfigNameAndModuleTypeId(dto.getMatchingConfigName(), moduleTypeId)) {
    //             throw new DuplicateKeyException("Matching config with name '" + dto.getMatchingConfigName() +
    //                     "' already exists for module type with id '" + moduleTypeId + "'");
    //         }
    //         entity.setMatchingConfigName(dto.getMatchingConfigName());
    //     }

    //     if (dto.getStatus() != null) {
    //         entity.setStatus(dto.getStatus());
    //     }

    //     entity.setUpdatedBy(getFullNameOrEmail());

    //     audit.log("Matching Configs ", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
    //             Map.of("Updating Matching Configs with id: " + id + " to: " , dto), "Updated By " + getFullNameOrEmail());

    //     MatchingConfig updated = repository.save(entity);
    //     return mapToDTO(updated);
    // }


    @Transactional
    public MatchingConfigResponseDto update(Long id, MatchingConfigUpdateRequest request) {

        MatchingConfig config = repository.findWithChildrenById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found"));

        // Update main fields
        config.setMatchingConfigName(request.getMatchingConfigName());
        config.setStatus(request.getStatus());

        /* =======================
           MATCHING RULES
           ======================= */
        Map<Long, MatchingRuleConfig> existingRules = config.getMatchingRuleConfigs()
                .stream()
                .collect(Collectors.toMap(MatchingRuleConfig::getId, r -> r));

        List<MatchingRuleConfig> updatedRules = new ArrayList<>();

        if (request.getRules() != null) {
            for (MatchingRuleConfigUpdateRequest dto : request.getRules()) {

                // NEW rule
                if (dto.getId() == null) {
                    MatchingRuleConfig rule = new MatchingRuleConfig();
                    rule.setMatchingConfig(config);
                    applyRuleUpdates(rule, dto);
                    updatedRules.add(rule);
                }
                // UPDATE rule
                else {
                    MatchingRuleConfig rule = existingRules.get(dto.getId());
                    if (rule == null) {
                        throw new ResourceNotFoundException("Invalid rule id: " + dto.getId());
                    }
                    applyRuleUpdates(rule, dto);
                    updatedRules.add(rule);
                }
            }
        }

        // Orphan removal happens here
        config.getMatchingRuleConfigs().clear();
        config.getMatchingRuleConfigs().addAll(updatedRules);

        /* =======================
           PAIR IDENTIFIERS
           ======================= */
        Map<Long, TransactionPairIdentifier> existingPairs = config.getTransactionPairIdentifiers()
                .stream()
                .collect(Collectors.toMap(TransactionPairIdentifier::getId, p -> p));

        List<TransactionPairIdentifier> updatedPairs = new ArrayList<>();

        if (request.getPairIdentifiers() != null) {
            for (TransactionPairIdentifierUpdateRequest dto : request.getPairIdentifiers()) {

                if (dto.getId() == null) {
                    TransactionPairIdentifier pair = new TransactionPairIdentifier();
                    pair.setMatchingConfig(config);
                    applyPairUpdates(pair, dto);
                    updatedPairs.add(pair);
                } else {
                    TransactionPairIdentifier pair = existingPairs.get(dto.getId());
                    if (pair == null) {
                        throw new ResourceNotFoundException("Invalid pair identifier id: " + dto.getId());
                    }
                    applyPairUpdates(pair, dto);
                    updatedPairs.add(pair);
                }
            }
        }

        config.getTransactionPairIdentifiers().clear();
        config.getTransactionPairIdentifiers().addAll(updatedPairs);

        return mapToResponse(config);
    }


    private void applyRuleUpdates(MatchingRuleConfig rule, MatchingRuleConfigUpdateRequest dto) {
        rule.setMatchingRuleName(dto.getMatchingRuleName());
        rule.setSourceColumn(dto.getSourceColumn());
        rule.setDestinationColumn(dto.getDestinationColumn());
        rule.setOperator(dto.getOperator());
        rule.setTolerance(dto.getTolerance());
        rule.setValue(dto.getValue());
        rule.setPairGroup(dto.getGroup());
        rule.setPriority(dto.getPriority());
        rule.setStatus(dto.getStatus());
    }


    private void applyPairUpdates(TransactionPairIdentifier pair, TransactionPairIdentifierUpdateRequest dto) {
        pair.setOperator(dto.getOperator());
        pair.setSourceColumn(dto.getSourceColumn());
        pair.setDestinationColumn(dto.getDestinationColumn());
        pair.setValue(dto.getValue());
        pair.setPairGroup(dto.getGroup());
        pair.setStatus(dto.getStatus());
    }


    private MatchingConfigResponseDto mapToResponse(MatchingConfig config) {
        MatchingConfigResponseDto response = new MatchingConfigResponseDto();
        response.setId(config.getId());
        response.setMatchingConfigName(config.getMatchingConfigName());
        response.setModuleTypeId(config.getModuleType().getId());
        response.setStatus(config.getStatus());
        response.setCreatedBy(config.getCreatedBy());
        response.setCreatedAt(config.getCreatedAt());

        response.setRules(
                config.getMatchingRuleConfigs().stream().map(rule -> {
                    MatchingRuleConfigResponseDto r = new MatchingRuleConfigResponseDto();
                    r.setId(rule.getId());
                    r.setMatchingRuleName(rule.getMatchingRuleName());
                    r.setSourceColumn(rule.getSourceColumn());
                    r.setDestinationColumn(rule.getDestinationColumn());
                    r.setOperator(rule.getOperator());
                    r.setTolerance(rule.getTolerance());
                    r.setPriority(rule.getPriority());
                    r.setStatus(rule.getStatus());
                    return r;
                }).toList()
        );

        response.setPairIdentifiers(
                config.getTransactionPairIdentifiers().stream().map(pair -> {
                    TransactionPairIdentifierResponse p = new TransactionPairIdentifierResponse();
                    p.setId(pair.getId());
                    p.setOperator(pair.getOperator());
                    p.setSourceColumn(pair.getSourceColumn());
                    p.setDestinationColumn(pair.getDestinationColumn());
                    p.setValue(pair.getValue());
                    p.setGroup(pair.getPairGroup());
                    p.setStatus(pair.getStatus());
                    return p;
                }).toList()
        );

        return response;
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
        dto.setStatus(entity.getStatus());
        return dto;
    }
}