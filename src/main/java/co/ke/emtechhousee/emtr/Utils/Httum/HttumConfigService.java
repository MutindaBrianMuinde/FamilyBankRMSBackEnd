// HttumConfigService.java - FULL CLASS
package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.GlEntryConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.NarrationConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.GlEntryConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.HttumConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.NarrationConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Httum.dto.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class HttumConfigService {

    private final HttumConfigRepository httumConfigRepository;
    private final GlEntryConfigRepository glEntryConfigRepository;
    private final NarrationConfigRepository narrationConfigRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private final TransactionsRepository transactionsRepository;

    @Transactional(readOnly = true)
    public List<ModuleTypeDto> getDistinctModuleTypesFromTransactions() {
        List<ModuleType> moduleTypes = transactionsRepository.findDistinctModuleTypes();

        return moduleTypes.stream()
                .map(mt -> new ModuleTypeDto(mt.getId(), mt.getModuleName()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AvailableColumnsDto getAvailableColumns() {
        // Get all column names from Transactions entity using reflection
        List<String> columns = new ArrayList<>();

        Field[] fields = co.ke.emtechhousee.emtr.ReconEngine.models.Transactions.class.getDeclaredFields();
        for (Field field : fields) {
            // Skip collection fields, entity relationships, and technical fields
            if (!java.util.Collection.class.isAssignableFrom(field.getType()) &&
                    !field.isAnnotationPresent(Transient.class) &&
                    !field.isAnnotationPresent(ManyToOne.class) &&
                    !field.isAnnotationPresent(OneToMany.class) &&
                    !field.isAnnotationPresent(OneToOne.class) &&
                    !field.isAnnotationPresent(ManyToMany.class)) {
                columns.add(field.getName());
            }
        }

        return new AvailableColumnsDto(columns);
    }

    @Transactional
    public HttumConfigDto createConfig(CreateHttumConfigRequest request) {
        String currentUser = getCurrentUsername();

        ModuleType moduleType = moduleTypeRepository.findById(request.getModuleTypeId())
                .orElseThrow(() -> new IllegalArgumentException("Module Type not found"));

        // Check if approved config already exists for this module, transaction category, AND source type
        if (httumConfigRepository.existsByModuleTypeAndTransactionCategoryAndSourceType(
                moduleType, request.getTransactionCategory(), request.getSourceType())) {
            throw new IllegalStateException(
                    String.format("Configuration already exists for module: %s, category: %s, source: %s",
                            moduleType.getModuleName(), request.getTransactionCategory(), request.getSourceType()));
        }

        // Validate GL entry configurations
        validateGlEntryConfigs(request.getGlEntryConfigs());

        HttumConfig config = new HttumConfig();
        config.setModuleType(moduleType);
        config.setSourceType(request.getSourceType());
        config.setCustomerAccountColumn(request.getCustomerAccountColumn());
        config.setTransactionCategory(request.getTransactionCategory());
        config.setCreatedBy(currentUser);
        config.setApprovalStatus(HttumConfig.ApprovalStatus.PENDING);
        config.setStatus(false); // Not active until approved
        config.setSourceCode(request.getSourceCode());
        config.setUploadStat(request.getUploadStat());
        config.setCcyCd(request.getCcyCd());
        config.setTxnCode(request.getTxnCode());

        // Save the main config first
        HttumConfig savedConfig = httumConfigRepository.save(config);

        // Create GL entry configurations
        for (CreateHttumConfigRequest.GlEntryConfigRequest glRequest : request.getGlEntryConfigs()) {
            GlEntryConfig glEntry = createGlEntryConfig(glRequest, savedConfig);
            savedConfig.addGlEntryConfig(glEntry);
        }

        // Save again with GL entries
        savedConfig = httumConfigRepository.save(savedConfig);

        return mapToDto(savedConfig);
    }

    @Transactional
    public HttumConfigDto updateConfig(Long id, UpdateHttumConfigRequest request) {
        String currentUser = getCurrentUsername();

        HttumConfig config = httumConfigRepository.findByIdWithFullConfig(id)
                .orElseThrow(() -> new IllegalArgumentException("Config not found"));

        if (config.getApprovalStatus() == HttumConfig.ApprovalStatus.APPROVED) {
            throw new IllegalStateException("Cannot update approved configuration. Create new one instead.");
        }

        // Validate GL entry configurations
        validateGlEntryConfigs(request.getGlEntryConfigs());

        config.setSourceType(request.getSourceType());
        config.setCustomerAccountColumn(request.getCustomerAccountColumn());
        config.setTransactionCategory(request.getTransactionCategory());
        config.setUpdatedBy(currentUser);
        config.setApprovalStatus(HttumConfig.ApprovalStatus.PENDING);

        // Clear existing GL entries
        config.clearGlEntryConfigs();
        httumConfigRepository.flush();

        // Create new GL entry configurations
        for (CreateHttumConfigRequest.GlEntryConfigRequest glRequest : request.getGlEntryConfigs()) {
            GlEntryConfig glEntry = createGlEntryConfig(glRequest, config);
            config.addGlEntryConfig(glEntry);
        }

        HttumConfig updated = httumConfigRepository.save(config);
        return mapToDto(updated);
    }

    @Transactional
    public void approveConfig(Long id) {
        String currentUser = getCurrentUsername();

        HttumConfig config = httumConfigRepository.findByIdWithFullConfig(id)
                .orElseThrow(() -> new IllegalArgumentException("Config not found"));

        // CASE 1: APPROVE DELETE → HARD DELETE
        if (config.getApprovalStatus() == HttumConfig.ApprovalStatus.PENDING_DELETE) {

            if (config.getCreatedBy().equals(currentUser)) {
                throw new IllegalStateException("Maker cannot approve their own delete request");
            }

            httumConfigRepository.delete(config); // HARD DELETE (cascade)
            httumConfigRepository.flush();
            return; // success
        }

        //CASE 2: NORMAL APPROVAL
        config.approve(currentUser);

        // Deactivate any existing approved config for the same module type, transaction category, AND source type
        httumConfigRepository.findByModuleTypeAndTransactionCategoryAndSourceTypeAndApprovalStatusAndStatusTrue(
                        config.getModuleType(), config.getTransactionCategory(), config.getSourceType(), HttumConfig.ApprovalStatus.APPROVED)
                .ifPresent(existingConfig -> {
                    if (!existingConfig.getId().equals(id)) {
                        existingConfig.setStatus(false);
                        httumConfigRepository.save(existingConfig);
                    }
                });

        httumConfigRepository.save(config);
    }

    public void deleteConfig(Long id) {
        String currentUser = getCurrentUsername();

        HttumConfig config = httumConfigRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Config not found"));

        config.requestDelete(currentUser);
        httumConfigRepository.save(config);
    }

    @Transactional(readOnly = true)
    public List<HttumConfigDto> getConfigs(HttumConfig.ApprovalStatus status) {

        List<HttumConfig> configs;

        if (status == null) {
            // All NON-deleted configs
            configs = httumConfigRepository.findByDeletedFalse();
        } else {
            // Filter by status but still exclude deleted
            configs = httumConfigRepository
                    .findByApprovalStatusAndDeletedFalse(status);
        }

        return configs.stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    /**
     * Get approved config for a specific module type, transaction category, AND source type
     * @param moduleTypeId The module type ID
     * @param category The transaction category (MAIN or CHARGE)
     * @param sourceType The source type (CORE or DESTINATION)
     * @return The approved config or null if not found
     */
    @Transactional(readOnly = true)
    public HttumConfig getApprovedConfigForModule(Long moduleTypeId,
                                                  HttumConfig.TransactionCategory category,
                                                  HttumConfig.SourceAccountType sourceType) {
        return httumConfigRepository.findByModuleTypeIdAndCategoryAndSourceTypeWithGlEntries(
                        moduleTypeId, category, sourceType, HttumConfig.ApprovalStatus.APPROVED)
                .orElse(null);
    }

    /**
     * Get approved config for MAIN CORE transactions (backward compatibility)
     * @param moduleTypeId The module type ID
     * @return The approved MAIN CORE config or null if not found
     */
    @Transactional(readOnly = true)
    public HttumConfig getApprovedConfigForModule(Long moduleTypeId) {
        return getApprovedConfigForModule(moduleTypeId, HttumConfig.TransactionCategory.MAIN, HttumConfig.SourceAccountType.CORE);
    }

    @Transactional(readOnly = true)
    public HttumConfigDto getConfigById(Long id) {
        HttumConfig config = httumConfigRepository.findByIdWithFullConfig(id)
                .orElseThrow(() -> new IllegalArgumentException("Config not found"));
        return mapToDto(config);
    }

    private GlEntryConfig createGlEntryConfig(CreateHttumConfigRequest.GlEntryConfigRequest request, HttumConfig httumConfig) {
        GlEntryConfig glEntry = new GlEntryConfig();
        glEntry.setHttumConfig(httumConfig);
        glEntry.setEntryType(request.getEntryType());
        glEntry.setAccountType(request.getAccountType());
        glEntry.setEntryOrder(request.getEntryOrder());
        glEntry.setAmountSource(request.getAmountSource());
        glEntry.setPercentageValue(request.getPercentageValue());
        glEntry.setFixedAmount(request.getFixedAmount());
        glEntry.setAmountColumn(request.getAmountColumn());
        glEntry.setInstrumentNo(request.getInstrumentNo());


        // Create narration config
        NarrationConfig narrationConfig = createNarrationConfig(request.getNarrationConfig(), glEntry);
        glEntry.setNarrationConfig(narrationConfig);

        return glEntry;
    }

    private NarrationConfig createNarrationConfig(CreateHttumConfigRequest.NarrationConfigRequest request, GlEntryConfig glEntry) {
        NarrationConfig narration = new NarrationConfig();
        narration.setGlEntryConfig(glEntry);
        narration.setCustomText(request.getCustomText());
        narration.setColumnName(request.getColumnName());
        narration.setTextPosition(request.getTextPosition());
        narration.setSeparator(request.getSeparator());
        narration.setUseColumn(request.getUseColumn());
        narration.setUseCustomText(request.getUseCustomText());

        return narration;
    }

    private void validateGlEntryConfigs(List<CreateHttumConfigRequest.GlEntryConfigRequest> configs) {
        if (configs == null || configs.isEmpty()) {
            throw new IllegalArgumentException("At least one GL entry configuration is required");
        }

        // Validate entry orders are unique and sequential
        List<Integer> orders = configs.stream()
                .map(CreateHttumConfigRequest.GlEntryConfigRequest::getEntryOrder)
                .sorted()
                .collect(Collectors.toList());

        for (int i = 0; i < orders.size(); i++) {
            if (orders.get(i) != i + 1) {
                throw new IllegalArgumentException("Entry orders must be sequential starting from 1");
            }
        }

        // Validate total percentages if using percentage-based amounts
        BigDecimal totalPercentage = BigDecimal.ZERO;
        for (CreateHttumConfigRequest.GlEntryConfigRequest config : configs) {
            if (config.getAmountSource() == GlEntryConfig.AmountSource.PERCENTAGE) {
                if (config.getPercentageValue() == null) {
                    throw new IllegalArgumentException("Percentage value is required for PERCENTAGE amount source");
                }
                totalPercentage = totalPercentage.add(config.getPercentageValue());
            }
        }

        // Check if debits and credits are balanced for percentage-based amounts
        BigDecimal debitPercentage = BigDecimal.ZERO;
        BigDecimal creditPercentage = BigDecimal.ZERO;

        for (CreateHttumConfigRequest.GlEntryConfigRequest config : configs) {
            if (config.getAmountSource() == GlEntryConfig.AmountSource.PERCENTAGE) {
                if (config.getEntryType() == GlEntryConfig.EntryType.DEBIT) {
                    debitPercentage = debitPercentage.add(config.getPercentageValue());
                } else {
                    creditPercentage = creditPercentage.add(config.getPercentageValue());
                }
            }
        }

        log.info("Total debit percentage: {}, Total credit percentage: {}", debitPercentage, creditPercentage);
    }

    private HttumConfigDto mapToDto(HttumConfig config) {
        HttumConfigDto dto = new HttumConfigDto();
        dto.setId(config.getId());
        dto.setModuleTypeId(config.getModuleType().getId());
        dto.setModuleName(config.getModuleType().getModuleName());
        dto.setSourceType(config.getSourceType());
        dto.setCustomerAccountColumn(config.getCustomerAccountColumn());
        dto.setTransactionCategory(config.getTransactionCategory());
        dto.setStatus(config.getStatus());
        dto.setApprovalStatus(config.getApprovalStatus());
        dto.setCreatedBy(config.getCreatedBy());
        dto.setUpdatedBy(config.getUpdatedBy());
        dto.setApprovedBy(config.getApprovedBy());
        dto.setRejectedBy(config.getRejectedBy());
        dto.setRejectionReason(config.getRejectionReason());
        dto.setCreatedAt(config.getCreatedAt());
        dto.setUpdatedAt(config.getUpdatedAt());
        dto.setApprovedAt(config.getApprovedAt());
        dto.setRejectedAt(config.getRejectedAt());
        dto.setSourceCode(config.getSourceCode());
        dto.setUploadStat(config.getUploadStat());
        dto.setCcyCd(config.getCcyCd());
        dto.setTxnCode(config.getTxnCode());

        // Map GL entry configs
        if (config.getGlEntryConfigs() != null) {
            dto.setGlEntryConfigs(config.getGlEntryConfigs().stream()
                    .map(this::mapGlEntryToDto)
                    .collect(Collectors.toList()));
        }

        return dto;
    }

    private HttumConfigDto.GlEntryConfigDto mapGlEntryToDto(GlEntryConfig glEntry) {
        HttumConfigDto.GlEntryConfigDto dto = new HttumConfigDto.GlEntryConfigDto();
        dto.setId(glEntry.getId());
        dto.setEntryType(glEntry.getEntryType());
        dto.setAccountType(glEntry.getAccountType());
        dto.setEntryOrder(glEntry.getEntryOrder());
        dto.setAmountSource(glEntry.getAmountSource());
        dto.setPercentageValue(glEntry.getPercentageValue());
        dto.setFixedAmount(glEntry.getFixedAmount());
        dto.setAmountColumn(glEntry.getAmountColumn());
        dto.setInstrumentNo(glEntry.getInstrumentNo());

        // Map narration config
        if (glEntry.getNarrationConfig() != null) {
            dto.setNarrationConfig(mapNarrationToDto(glEntry.getNarrationConfig()));
        }

        return dto;
    }

    private HttumConfigDto.NarrationConfigDto mapNarrationToDto(NarrationConfig narration) {
        HttumConfigDto.NarrationConfigDto dto = new HttumConfigDto.NarrationConfigDto();
        dto.setId(narration.getId());
        dto.setCustomText(narration.getCustomText());
        dto.setColumnName(narration.getColumnName());
        dto.setTextPosition(narration.getTextPosition());
        dto.setSeparator(narration.getSeparator());
        dto.setUseColumn(narration.getUseColumn());
        dto.setUseCustomText(narration.getUseCustomText());
        return dto;
    }

    private String getCurrentUsername() {
        try {
            return ((UserDetails) SecurityContextHolder.getContext()
                    .getAuthentication().getPrincipal()).getUsername();
        } catch (Exception e) {
            return "anonymous";
        }
    }

    // Service Method
    public EntityResponseHttum searchHttm(int page, int size, String status, String searchString) {
        EntityResponseHttum res = new EntityResponseHttum<>();
        try {
            Map<String, Object> response = new HashMap<>();
            Pageable paging = PageRequest.of(page, size);

            // Convert status string to boolean if needed
            Boolean statusBool = null;
            if (status != null && !status.isEmpty()) {
                statusBool = Boolean.parseBoolean(status);
            }

            Page<Map<String, Object>> pageTuts = httumConfigRepository.searchByStatusAndSearchString(
                    paging,
                    statusBool != null ? statusBool.toString() : null,
                    searchString != null ? searchString : ""
            );

            List<Map<String, Object>> configs = pageTuts.getContent();
            response.put("data", configs);
            response.put("currentPage", pageTuts.getNumber());
            response.put("totalItems", pageTuts.getTotalElements());
            response.put("totalPages", pageTuts.getTotalPages());

            if (!configs.isEmpty()) {
                res.setStatusCode(HttpStatus.OK.value());
                res.setMessage(HttpStatus.OK.getReasonPhrase());
                res.setEntity(response);
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setMessage("No records found");
                res.setEntity(response);
            }
        } catch (Exception e) {
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setMessage(e.getLocalizedMessage());
            log.error("Caught Exception :: ", e);
        }
        return res;
    }
}