package co.ke.emtechhousee.emtr.Settlements.visa.service;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.visa.VisaSettlementProcessor;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Dedicated service for Visa Settlement operations.
 *
 * This service owns all VISASETTLEMENTS logic independently of
 * the shared {@code SettlementService}. It is wired directly into
 * {@code VisaSettlementController}.
 *
 * Responsibilities:
 *  - Validate the module belongs to VISASETTLEMENTS reconType
 *  - Delegate processing to {@link VisaSettlementProcessor}
 *  - Fetch / search saved {@link Settlements} records and map to DTOs
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VisaSettlementService {

    private final VisaSettlementProcessor visaSettlementProcessor;
    private final SettlementRepository    settlementRepository;
    private final ModuleTypeRepo          moduleTypeRepo;

    // ─────────────────────────────────────────────────────────────────────────
    // Process — read all 5 files and persist
    // ─────────────────────────────────────────────────────────────────────────

    public SettlementProcessResponse process(SettlementProcessRequest request) {
        ModuleType moduleType = resolveAndValidate(request.getModuleTypeId());
        log.info("[VisaSettlementService] Processing moduleType={} date={}",
                moduleType.getModuleName(), request.getSettlementDate());
        return visaSettlementProcessor.process(request);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fetch paged settlements
    // ─────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> fetchSettlements(
            SettlementProcessRequest request, Pageable pageable) {
        resolveAndValidate(request.getModuleTypeId());
        Date settlementDate = parseDate(request.getSettlementDate());
        Page<Settlements> page = settlementRepository.findByModuleAndDate(
                request.getModuleTypeId(), settlementDate, pageable);
        return page.map(this::toDto);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Search settlements
    // ─────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> searchSettlements(
            SettlementProcessRequest request, String search, Pageable pageable) {
        resolveAndValidate(request.getModuleTypeId());
        Date settlementDate = parseDate(request.getSettlementDate());
        Page<Settlements> page = settlementRepository.searchSettlements(
                request.getModuleTypeId(), request.getSessionId(),
                settlementDate, search, pageable);
        return page.map(this::toDto);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Validate module belongs to VISASETTLEMENTS
    // ─────────────────────────────────────────────────────────────────────────

    public ModuleType resolveAndValidate(Long moduleTypeId) {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceValidationException(
                        "Module not found: " + moduleTypeId));

        if (!Boolean.TRUE.equals(moduleType.getStatus())) {
            throw new ResourceValidationException("Module is not active");
        }

        if (!ModuleType.ProcessType.SETTLEMENT.equals(moduleType.getProcessType())) {
            throw new ResourceValidationException(
                    "Module is not configured for SETTLEMENT processing");
        }

        if (!ReconType.VISASETTLEMENTS.equals(moduleType.getReconType())) {
            throw new ResourceValidationException(
                    "Module reconType must be VISASETTLEMENTS, found: "
                            + moduleType.getReconType());
        }

        return moduleType;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Mapping
    // ─────────────────────────────────────────────────────────────────────────

    private SettlementTransactionsDTO toDto(Settlements s) {
        return SettlementTransactionsDTO.builder()
                .id(s.getId())
                .transactionType(s.getTransactionType())
                .glAccount(s.getGl_account())
                .cardNumber(s.getCardNumber())
                .settlementDate(s.getSettlementDate())
                .referenceNumber(s.getReferenceNumber())
                .settlementAmount(s.getSettlementAmount())
                .subsidiary(s.getSubsidiary())
                .currency(s.getCurrency())
                .partTranType(s.getPartTranType())
                .transParticular(s.getTransParticular())
                .terminalNumber(s.getTerminalNumber())
                .accountNumber(s.getAccountNumber())
                .moduleTypeId(s.getModuleType() != null ? s.getModuleType().getId() : null)
                .moduleName(s.getModuleType() != null ? s.getModuleType().getModuleName() : null)
                .glMaintenanceId(s.getGlMaintenance() != null ? s.getGlMaintenance().getId() : null)
                .glName(s.getGlMaintenance() != null ? s.getGlMaintenance().getGlName() : null)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Utilities
    // ─────────────────────────────────────────────────────────────────────────

    private Date parseDate(String dateStr) {
        if (dateStr == null || dateStr.isBlank()) return null;
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (Exception e) {
            log.warn("[VisaSettlementService] Cannot parse date: {}", dateStr);
            return null;
        }
    }
}


