package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.services;

import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierResponseDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierUpdateDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.*;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.*;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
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
    private ChargeIdentifierRepository chargeIdentifierRepository;
    private final GlMaintenanceRepository glMaintenanceRepo;
    @Autowired
    private ObjectMapper objectMapper;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Transactional
    public MatchingConfigResponseDto create(MatchingConfigCreateRequest request) {

        // 1. Prevent duplicates
        // if (repository.existsByMatchingConfigNameAndModuleTypeId(request.getMatchingConfigName(), request.getModuleTypeId())) {
        //     throw new DuplicateKeyException("Matching config already exists for this module type");
        // }

        if (repository.existsByModuleTypeIdAndDeletedByIsNull(request.getModuleTypeId())) {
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
                // attach conditions if provided
                if (ruleDto.getMatchConditions() != null && !ruleDto.getMatchConditions().isEmpty()) {
                    validateConditions(ruleDto.getMatchConditions());
                    ruleDto.getMatchConditions().stream()
                            .sorted(Comparator.comparingInt(MatchingConditionRequestDto::getSequenceOrder))
                            .forEach(condDto -> {
                                MatchCondition condition = new MatchCondition();
                                condition.setMatchingRuleConfig(rule);
                                condition.setAppliedTo(condDto.getAppliedTo());
                                condition.setApplyToSpecificColumn(condDto.getApplyToSpecificColumn());
                                condition.setColumnName(
                                        Boolean.TRUE.equals(condDto.getApplyToSpecificColumn())
                                                ? condDto.getColumnName() : null);
                                condition.setOperator(condDto.getOperator());
                                condition.setConditionValue(condDto.getConditionValue());
                                condition.setLogicalOperator(condDto.getLogicalOperator());
                                condition.setSequenceOrder(condDto.getSequenceOrder());
                                condition.setStatus(condDto.getStatus() != null ? condDto.getStatus() : true);
                                condition.setCreatedBy(getFullNameOrEmail());
                                rule.getMatchConditions().add(condition);
                            });
                }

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
        if (request.getDuplicateKeys() != null) {
            DuplicateKeysIdentifier duplicateKeys = new DuplicateKeysIdentifier();

            duplicateKeys.setMatchingConfig(matchingConfig);
            duplicateKeys.setSourceColumns(request.getDuplicateKeys().sourceColumns());
            duplicateKeys.setDestinationColumns(request.getDuplicateKeys().destinationColumns());

            matchingConfig.setDuplicateKeysIdentifier(duplicateKeys);

        }

        if (request.getChargeIdentifiers() != null && !request.getChargeIdentifiers().isEmpty()) {

            if (matchingConfig.getChargeIdentifiers() == null) {
                matchingConfig.setChargeIdentifiers(new ArrayList<>());
            }

            request.getChargeIdentifiers().forEach(dto -> {

                GlMaintenance gl = glMaintenanceRepo.findById(dto.getGlMaintenanceId())
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "GL Maintenance not found: " + dto.getGlMaintenanceId()
                                )
                        );

                ChargeIdentifier chargeIdentifier = new ChargeIdentifier();
                chargeIdentifier.setModuleType(moduleType);
                chargeIdentifier.setGlMaintenance(gl);
                chargeIdentifier.setSourceType(dto.getSourceType());
                chargeIdentifier.setIdentificationType(dto.getIdentificationType());
                chargeIdentifier.setMatchingConfig(matchingConfig);
                String json = null;
                try {
                    json = objectMapper.writeValueAsString(dto.getConditions());
                } catch (JsonProcessingException e) {
                    throw new RuntimeException(e);
                }
                chargeIdentifier.setConditions(json);

                matchingConfig.getChargeIdentifiers().add(chargeIdentifier);
            });
        }

        // 6. Save ONCE
        MatchingConfig saved = repository.save(matchingConfig);

        return mapToResponse(saved);
    }


    @Transactional(readOnly = true)
    public MatchingConfigResponseDto getById(Long id) {

        MatchingConfig config = repository.findWithChildrenById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found"));

        return mapToResponse(config);
    }


    public Page<MatchingConfigResponseDto> getAllMatchingConfigs(Pageable pageable) {
        Page<MatchingConfig> entityPage = repository.findByDeletedByIsNull(pageable);
        return entityPage.map(this::mapToResponse);
    }

    public Page<MatchingConfigResponseDto> search(String keyword, Pageable pageable) {
        Page<MatchingConfig> results = repository.search(keyword, pageable);
        audit.log("Matching Configs ", AuditEventType.READ, AuditEventStatus.SUCCESS,
                Map.of("Searching matching configs ", keyword), "Searced By " + getFullNameOrEmail());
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
    public MatchingConfigResponseDto update(Long id, MatchingConfigUpdateRequest request) {

        MatchingConfig config = repository.findWithChildrenById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching config not found"));



        // Update main fields
        config.setMatchingConfigName(request.getMatchingConfigName());
        //config.setStatus(request.getStatus());
        if (request.getStatus() != null) {
            config.setStatus(request.getStatus());
        }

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
                    rule.setCreatedBy(getFullNameOrEmail());
                    rule.setCreatedAt(LocalDateTime.now());
                    updatedRules.add(rule);
                }
                // UPDATE rule
                else {
                    MatchingRuleConfig rule = existingRules.get(dto.getId());
                    if (rule == null) {
                        throw new ResourceNotFoundException("Invalid rule id: " + dto.getId());
                    }
                    applyRuleUpdates(rule, dto);
                    rule.setUpdatedBy(getFullNameOrEmail());
                    rule.setUpdatedAt(LocalDateTime.now());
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
                    pair.setCreatedBy(getFullNameOrEmail());
                    pair.setCreatedAt(LocalDateTime.now());
                    updatedPairs.add(pair);
                } else {
                    TransactionPairIdentifier pair = existingPairs.get(dto.getId());
                    if (pair == null) {
                        throw new ResourceNotFoundException("Invalid pair identifier id: " + dto.getId());
                    }
                    applyPairUpdates(pair, dto);
                    pair.setUpdatedBy(getFullNameOrEmail());
                    pair.setUpdatedAt(LocalDateTime.now());
                    updatedPairs.add(pair);
                }
            }
        }



        config.getTransactionPairIdentifiers().clear();
        config.getTransactionPairIdentifiers().addAll(updatedPairs);


        if (request.getDuplicateKeys() != null) {
            DuplicateKeysIdentifier dk = config.getDuplicateKeysIdentifier();
            if (dk == null) {
                dk = new DuplicateKeysIdentifier();
                dk.setMatchingConfig(config);
                dk.setCreatedBy(getFullNameOrEmail());
                dk.setCreatedAt(LocalDateTime.now());
                dk.setSourceColumns(request.getDuplicateKeys().sourceColumns());
                dk.setDestinationColumns(request.getDuplicateKeys().destinationColumns());
                config.setDuplicateKeysIdentifier(dk);
            }
            dk.setMatchingConfig(config);
            dk.setUpdatedBy(getFullNameOrEmail());
            dk.setUpdatedAt(LocalDateTime.now());
            dk.setSourceColumns(request.getDuplicateKeys().sourceColumns());
            dk.setDestinationColumns(request.getDuplicateKeys().destinationColumns());

        }
         /* =======================
           CHARGE IDENTIFIERS
           ======================= */
        Map<Long, ChargeIdentifier> existingChargeIdentifier = config.getChargeIdentifiers()
                .stream()
                .collect(Collectors.toMap(ChargeIdentifier::getId, x -> x));

        List<ChargeIdentifier> chargeIdentifiers = new ArrayList<>();

        if (request.getChargeIdentifiers() != null) {
            ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Module type not found"));

            for (ChargeIdentifierUpdateDTO chargeIdentifierUpdateDTO : request.getChargeIdentifiers()) {
                GlMaintenance gl = glMaintenanceRepo.findById(chargeIdentifierUpdateDTO.getGlMaintenanceId())
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "GL Maintenance not found: " + chargeIdentifierUpdateDTO.getGlMaintenanceId()
                                )
                        );
                if (chargeIdentifierUpdateDTO.getId() == null) {
                    ChargeIdentifier chargeIdentifier = new ChargeIdentifier();
                    chargeIdentifier.setGlMaintenance(gl);
                    chargeIdentifier.setModuleType(moduleType);
                    chargeIdentifier.setMatchingConfig(config);
                    chargeIdentifier.setIdentificationType(chargeIdentifierUpdateDTO.getIdentificationType());
                    applyChargeUpdates(chargeIdentifier, chargeIdentifierUpdateDTO);
                    chargeIdentifier.setCreatedBy(getFullNameOrEmail());
                    chargeIdentifier.setCreatedAt(LocalDateTime.now());
                    chargeIdentifiers.add(chargeIdentifier);
                } else {
                    ChargeIdentifier chargeIdentifier = existingChargeIdentifier.get(chargeIdentifierUpdateDTO.getId());
                    if (chargeIdentifier == null) {
                        throw new ResourceNotFoundException("Invalid charge identifier id: " + chargeIdentifierUpdateDTO.getId());
                    }
                    applyChargeUpdates(chargeIdentifier, chargeIdentifierUpdateDTO);
                    chargeIdentifier.setUpdatedBy(getFullNameOrEmail());
                    chargeIdentifier.setUpdatedAt(LocalDateTime.now());
                    chargeIdentifiers.add(chargeIdentifier);
                }
            }
        }

        config.getChargeIdentifiers().clear();
        config.getChargeIdentifiers().addAll(chargeIdentifiers);



        // Update main config audit fields
        config.setUpdatedBy(getFullNameOrEmail());
        config.setUpdatedAt(LocalDateTime.now());

        // Save and return
        MatchingConfig saved = repository.save(config);
        return mapToResponse(saved);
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
        if (dto.getMatchConditions() != null) {
            validateConditions(dto.getMatchConditions());
            syncConditions(rule, dto.getMatchConditions());
        }
    }

    private void syncConditions(MatchingRuleConfig rule, List<MatchingConditionRequestDto> incoming) {
        String actor = getFullNameOrEmail();

        Map<Long, MatchCondition> existingById = rule.getMatchConditions().stream()
                .filter(c -> c.getId() != null)
                .collect(Collectors.toMap(MatchCondition::getId, c -> c));

        Set<Long> incomingIds = incoming.stream()
                .map(MatchingConditionRequestDto::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        rule.getMatchConditions().removeIf(c -> c.getId() != null && !incomingIds.contains(c.getId()));

        for (MatchingConditionRequestDto dto : incoming) {
            if (dto.getId() != null && existingById.containsKey(dto.getId())) {
                MatchCondition existing = existingById.get(dto.getId());
                if (dto.getAppliedTo() != null) existing.setAppliedTo(dto.getAppliedTo());
                if (dto.getApplyToSpecificColumn() != null) {
                    existing.setApplyToSpecificColumn(dto.getApplyToSpecificColumn());
                    existing.setColumnName(
                            Boolean.TRUE.equals(dto.getApplyToSpecificColumn())
                                    ? dto.getColumnName() : null);
                }
                if (dto.getOperator() != null) existing.setOperator(dto.getOperator());
                if (dto.getConditionValue() != null) existing.setConditionValue(dto.getConditionValue());
                if (dto.getLogicalOperator() != null) existing.setLogicalOperator(dto.getLogicalOperator());
                if (dto.getSequenceOrder() != null) existing.setSequenceOrder(dto.getSequenceOrder());
                if (dto.getStatus() != null) existing.setStatus(dto.getStatus());
                existing.setUpdatedBy(actor);
                existing.setUpdatedAt(LocalDateTime.now());
            } else {
                MatchCondition condition = new MatchCondition();
                condition.setMatchingRuleConfig(rule);
                condition.setAppliedTo(dto.getAppliedTo());
                condition.setApplyToSpecificColumn(dto.getApplyToSpecificColumn());
                condition.setColumnName(
                        Boolean.TRUE.equals(dto.getApplyToSpecificColumn())
                                ? dto.getColumnName() : null);
                condition.setOperator(dto.getOperator());
                condition.setConditionValue(dto.getConditionValue());
                condition.setLogicalOperator(dto.getLogicalOperator());
                condition.setSequenceOrder(dto.getSequenceOrder());
                condition.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
                condition.setCreatedBy(actor);
                rule.getMatchConditions().add(condition);
            }
        }
    }

    private void validateConditions(List<MatchingConditionRequestDto> conditions) {
        if (conditions == null || conditions.isEmpty()) return;

        List<MatchingConditionRequestDto> sorted = conditions.stream()
                .sorted(Comparator.comparingInt(MatchingConditionRequestDto::getSequenceOrder))
                .toList();

        Set<Integer> seen = new HashSet<>();
        for (MatchingConditionRequestDto c : sorted) {
            if (!seen.add(c.getSequenceOrder())) {
                throw new ResourceValidationException(
                        "Duplicate sequence order: " + c.getSequenceOrder()
                                + ". Each condition must have a unique sequence order");
            }
        }

        if (sorted.get(0).getLogicalOperator() != null) {
            throw new ResourceValidationException(
                    "The first condition (lowest sequence order) must not have a logical operator " +
                            "— it is the anchor condition");
        }

        for (int i = 1; i < sorted.size(); i++) {
            MatchingConditionRequestDto c = sorted.get(i);
            if (c.getLogicalOperator() == null) {
                throw new ResourceValidationException(
                        "Condition at sequence " + c.getSequenceOrder()
                                + " must specify a logical operator: AND or OR");
            }
            validateConditionValue(c);
        }

        validateConditionValue(sorted.get(0));
    }

    private void validateConditionValue(MatchingConditionRequestDto dto) {
        if (Boolean.TRUE.equals(dto.getApplyToSpecificColumn())
                && (dto.getColumnName() == null || dto.getColumnName().isBlank())) {
            throw new ResourceValidationException(
                    "Column name is required when applyToSpecificColumn is true " +
                            "(sequence: " + dto.getSequenceOrder() + ")");
        }
        if (dto.getOperator() != MatchConditionOperator.IS_EMPTY
                && (dto.getConditionValue() == null || dto.getConditionValue().isBlank())) {
            throw new ResourceValidationException(
                    "Condition value is required for operator: " + dto.getOperator()
                            + " (sequence: " + dto.getSequenceOrder() + ")");
        }
        if (dto.getOperator() == MatchConditionOperator.LENGTH_GREATER_THAN
                || dto.getOperator() == MatchConditionOperator.LENGTH_LESS_THAN
                || dto.getOperator() == MatchConditionOperator.LENGTH_EQUALS) {
            try {
                Integer.parseInt(dto.getConditionValue());
            } catch (NumberFormatException e) {
                throw new ResourceValidationException(
                        "Condition value must be a valid integer for operator: "
                                + dto.getOperator() + ". Got: " + dto.getConditionValue()
                                + " (sequence: " + dto.getSequenceOrder() + ")");
            }
        }
    }

    private void applyPairUpdates(TransactionPairIdentifier pair, TransactionPairIdentifierUpdateRequest dto) {
        pair.setOperator(dto.getOperator());
        pair.setSourceColumn(dto.getSourceColumn());
        pair.setDestinationColumn(dto.getDestinationColumn());
        pair.setValue(dto.getValue());
        pair.setPairGroup(dto.getGroup());
        pair.setStatus(dto.getStatus());
    }

    private void applyChargeUpdates(ChargeIdentifier chargeIdentifier, ChargeIdentifierUpdateDTO dto) {
        chargeIdentifier.setSourceType(dto.getSourceType());
        String json = null;
        try {
            json = objectMapper.writeValueAsString(dto.getConditions());
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
        chargeIdentifier.setConditions(json);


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
                    r.setMatchConditions(
                            rule.getMatchConditions() == null
                                    ? List.of()
                                    : rule.getMatchConditions().stream()
                                    .sorted(Comparator.comparingInt(MatchCondition::getSequenceOrder))
                                    .map(c -> {
                                        MatchConditionResponseDto cd = new MatchConditionResponseDto();
                                        cd.setId(c.getId());
                                        cd.setAppliedTo(c.getAppliedTo());
                                        cd.setApplyToSpecificColumn(c.getApplyToSpecificColumn());
                                        cd.setColumnName(c.getColumnName());
                                        cd.setOperator(c.getOperator());
                                        cd.setConditionValue(c.getConditionValue());
                                        cd.setLogicalOperator(c.getLogicalOperator());
                                        cd.setSequenceOrder(c.getSequenceOrder());
                                        cd.setStatus(c.getStatus());
                                        cd.setCreatedAt(c.getCreatedAt());
                                        cd.setCreatedBy(c.getCreatedBy());
                                        cd.setUpdatedAt(c.getUpdatedAt());
                                        cd.setUpdatedBy(c.getUpdatedBy());
                                        return cd;
                                    })
                                    .collect(Collectors.toList())
                    );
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
        DuplicateKeysIdentifier dk = config.getDuplicateKeysIdentifier();

        if (dk != null) {
            DuplicateKeyResponseDTO duplicateKeyResponseDTO = new DuplicateKeyResponseDTO(
                    dk.getId(),
                    dk.getSourceColumns(),
                    dk.getDestinationColumns()
            );
            response.setDuplicateKeyResponseDTO(duplicateKeyResponseDTO);
        }

        if (config.getChargeIdentifiers() != null) {
            response.setChargeIdentifiers(
                    config.getChargeIdentifiers().stream().map(ci -> {

                        Object conditionsObj = null;
                        try {
                            conditionsObj = objectMapper.readValue(
                                    ci.getConditions(),
                                    Object.class
                            );
                        } catch (Exception e) {
                            throw new RuntimeException("Failed to parse charge identifier conditions", e);
                        }

                        ChargeIdentifierResponseDTO dto = new ChargeIdentifierResponseDTO();
                        dto.setId(ci.getId());
                        dto.setGlMaintenanceId(ci.getGlMaintenance().getId());
                        dto.setSourceType(ci.getSourceType());
                        dto.setIdentificationType(ci.getIdentificationType());
                        dto.setConditions(conditionsObj);

                        return dto;
                    }).toList()
            );
        }

        return response;
    }


    @Transactional
    public void delete(Long id) {

        MatchingConfig entity = repository.findWithChildrenById(id).orElseThrow(() -> new ResourceNotFoundException("Matching config not found with id: " + id));

        audit.log("Matching Configs", AuditEventType.DELETE, AuditEventStatus.SUCCESS, Map.of("Deleted matching config ID", id), "Deleted By: " + getFullNameOrEmail());

        repository.delete(entity);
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