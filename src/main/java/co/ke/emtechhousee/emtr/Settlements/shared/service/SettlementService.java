package co.ke.emtechhousee.emtr.Settlements.shared.service;

import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtPostingFileService;
import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtSettlementService;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewSummary;
import co.ke.emtechhousee.emtr.Settlements.pesalink.processors.PesalinkSettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtReportRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtSettleRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.PostingFileResult;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class SettlementService {

    private final Map<String, SettlementProcessor> processors;
    private final Map<String, PostingFileGenerator> postingGenerators;
    private final ModuleTypeRepo moduleTypeRepository;
    private final SettlementRepository settlementRepository;
    private final PesalinkSettlementProcessor pesalinkSettlementProcessor;
    private final ImtSettlementService imtSettlementService;
    private final ImtPostingFileService imtPostingFileService;
    private final GlMaintenanceRepository glMaintenanceRepository;

    public Object process(SettlementProcessRequest request) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            pesalinkSettlementProcessor.save(request, moduleType);
            return null;
        }

        if (ReconType.IMTS.equals(moduleType.getReconType())) {
            Long glId = moduleType.getGlMaintenances().stream()
                    .findFirst()
                    .orElseThrow(() -> new RuntimeException(
                            "No GL Maintenance linked to module: " + moduleType.getModuleName()))
                    .getId();
            ImtSettleRequest imtReq = new ImtSettleRequest();
            imtReq.setGlMaintenanceId(glId);
            imtReq.setReconDate(request.getSettlementDate());
            // Normalise: strip underscores/spaces then match substring
            String name = moduleType.getModuleName().toUpperCase().replaceAll("[_\\s]", "");
            String message;
            if (name.contains("MONEYGRAM")) {
                message = imtSettlementService.settleMoneygram(imtReq);
            } else if (name.contains("WESTERNUNION") || name.contains("WESTERN")) {
                message = imtSettlementService.settleWesternUnion(imtReq);
            } else {
                throw new RuntimeException("Unknown IMTS module: " + moduleType.getModuleName());
            }
            return Map.of("status", "SUCCESS", "message", message, "module", moduleType.getModuleName());
        }

        SettlementProcessor processor = processors.get(moduleType.getModuleName().toUpperCase());
        if (processor == null) {
            throw new RuntimeException("No processor found for module: " + moduleType.getModuleName());
        }
        return processor.process(request);
    }

    public Map<String, Object> previewSettlement(SettlementProcessRequest request, Pageable pageable) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (!ReconType.PESALINK.equals(moduleType.getReconType())) {
            throw new ResourceValidationException(
                    "Preview is only supported for PESALINK modules.");
        }

        // Build all rows once — summary computed from full list, pagination applied after
        List<ReviewRow> allRows = pesalinkSettlementProcessor.buildAllRowsFromFile(request, moduleType);

        // Summary always reflects full dataset regardless of page
        ReviewSummary summary = pesalinkSettlementProcessor.computeReviewSummary(allRows);

        // Paginate in memory
        int start = (int) pageable.getOffset();
        int end   = Math.min(start + pageable.getPageSize(), allRows.size());
        List<ReviewRow> pageContent = start > allRows.size()
                ? Collections.emptyList()
                : allRows.subList(start, end);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("content",       pageContent);
        response.put("page",          pageable.getPageNumber());
        response.put("size",          pageable.getPageSize());
        response.put("totalElements", allRows.size());
        response.put("totalPages",    (int) Math.ceil((double) allRows.size() / pageable.getPageSize()));
        response.put("summary",       summary);   // always full dataset totals
        return response;
    }



    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> fetchSettlementsPaged(
            SettlementProcessRequest request, Pageable pageable) {
        try {
            ModuleType moduleType = moduleTypeRepository.findById(request.getModuleTypeId())
                    .orElse(null);

            boolean isPesalink = moduleType != null
                    && ReconType.PESALINK.equals(moduleType.getReconType());

            Date settlementDate = null;
            if (request.getSettlementDate() != null) {
                settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                        .parse(request.getSettlementDate());
            }

            Page<Settlements> page = settlementRepository.findByModuleAndDate(
                    request.getModuleTypeId(), settlementDate, pageable);

            if (!isPesalink) {
                return page.map(s -> toDto(s, null, null, null, null, null));
            }

            // For Pesalink — compute summary across the full session then attach to every row
            Date finalSettlementDate = settlementDate;
            List<Settlements> allForSession = (request.getSessionId() != null && finalSettlementDate != null)
                    ? settlementRepository.findAllForSession(
                    request.getModuleTypeId(), request.getSessionId(), finalSettlementDate)
                    : page.getContent();

            List<ReviewRow> allRows = pesalinkSettlementProcessor.buildAllRows(
                    request.getModuleTypeId(),
                    request.getSessionId(),
                    request.getSettlementDate(),
                    finalSettlementDate,
                    moduleType);

            ReviewSummary summary = pesalinkSettlementProcessor.computeReviewSummary(allRows);

            List<SettlementTransactionsDTO> dtos = page.getContent().stream()
                    .map(s -> toDto(
                            s,
                            summary.totalCredits(),
                            summary.totalDebits(),
                            summary.netSettlement(),
                            summary.totalCreditCount(),
                            summary.totalDebitCount()))
                    .toList();

            return new PageImpl<>(dtos, pageable, page.getTotalElements());

        } catch (ResourceValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Error fetching settlements: " + e.getMessage(), e);
        }
    }


    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> searchSettlements(SettlementProcessRequest request, String search,  Pageable pageable) {

        try {
            ModuleType moduleType = moduleTypeRepository.findById(request.getModuleTypeId()).orElse(null);

            boolean isPesalink = moduleType != null
                    && ReconType.PESALINK.equals(moduleType.getReconType());

            Date settlementDate = null;
            if (request.getSettlementDate() != null) {
                settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                        .parse(request.getSettlementDate());
            }

            Page<Settlements> page = settlementRepository.searchSettlements(request.getModuleTypeId(), request.getSessionId(), settlementDate, search, pageable);

            if (!isPesalink) {
                return page.map(s -> toDto(s, null, null, null, null, null));
            }

            Date finalSettlementDate = settlementDate;

            List<ReviewRow> allRows = pesalinkSettlementProcessor.buildAllRows(request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate(), finalSettlementDate, moduleType);

            ReviewSummary summary = pesalinkSettlementProcessor.computeReviewSummary(allRows);

            List<SettlementTransactionsDTO> dtos = page.getContent().stream()
                    .map(s -> toDto(
                            s,
                            summary.totalCredits(),
                            summary.totalDebits(),
                            summary.netSettlement(),
                            summary.totalCreditCount(),
                            summary.totalDebitCount()))
                    .toList();

            return new PageImpl<>(dtos, pageable, page.getTotalElements());

        } catch (Exception e) {
            throw new RuntimeException("Error searching settlements: " + e.getMessage(), e);
        }
    }

    public Object generatePostingFile(SettlementProcessRequest request) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            return pesalinkSettlementProcessor.generate(request);
        }

        if (ReconType.IMTS.equals(moduleType.getReconType())) {
            return imtPostingFileService.generate(request, moduleType);
        }

        PostingFileGenerator generator = postingGenerators.get(
                moduleType.getModuleName().toUpperCase());
        if (generator == null) {
            throw new RuntimeException("No posting generator for module: " + moduleType.getModuleName());
        }
        return generator.generate(request);
    }

    public Page<ReviewRow> getSettlementRecords(SettlementProcessRequest request, Pageable pageable) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            Date parsedDate = pesalinkSettlementProcessor.parseSettlementDate(request.getSettlementDate());
            return pesalinkSettlementProcessor.getSettlementRows(request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate(), moduleType, pageable);
        }

        return null;
    }

    public ModuleType resolveAndValidateModule(Long moduleTypeId) {
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceValidationException("Invalid moduleTypeId"));
        if (!Boolean.TRUE.equals(moduleType.getStatus())) {
            throw new ResourceValidationException("Module must be active");
        }
        if (!ModuleType.ProcessType.SETTLEMENT.equals(moduleType.getProcessType())) {
            throw new ResourceValidationException(
                    "Feature only available for modules maintained for SETTLEMENTS");
        }
        return moduleType;
    }

    private SettlementTransactionsDTO toDto(Settlements s,
                                            BigDecimal totalCredits,
                                            BigDecimal totalDebits,
                                            BigDecimal netSettlement,
                                            Long totalCreditCount,
                                            Long totalDebitCount) {
        return SettlementTransactionsDTO.builder()
                .id(s.getId())
                .transactionType(s.getTransactionType())
                .glAccount(s.getGl_account())
                .cardNumber(s.getCardNumber())
                .settlementDate(s.getSettlementDate())
                .referenceNumber(s.getReferenceNumber())
                .settlementAmount(s.getSettlementAmount())
                .subsidiary(s.getSubsidiary())
                .partTranType(s.getPartTranType())
                .transParticular(s.getTransParticular())
                .terminalNumber(s.getTerminalNumber())
                .moduleName(s.getModuleType() != null ? s.getModuleType().getModuleName() : null)
                .glName(s.getGlMaintenance() != null ? s.getGlMaintenance().getGlName() : null)
                .moduleTypeId(s.getModuleType() != null ? s.getModuleType().getId() : null)
                .glMaintenanceId(s.getGlMaintenance() != null ? s.getGlMaintenance().getId() : null)
                .totalCredits(totalCredits)
                .totalDebits(totalDebits)
                .netSettlement(netSettlement)
                .totalCreditCount(totalCreditCount)
                .totalDebitCount(totalDebitCount)
                // IMT-specific fields
                .tranId(s.getTranId())
                .legacyId(s.getLegacyId())
                .branchCode(s.getBranchCode())
                .branchName(s.getBranchName())
                .baseAmount(s.getBaseAmount())
                .feeAmount(s.getFeeAmount())
                .commAmount(s.getCommAmount())
                .totalAmount(s.getTotalAmount())
                .build();
    }

    public Object generateMonthlyReport(SettlementProcessRequest request) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());
        if (ReconType.IMTS.equals(moduleType.getReconType())) {
            return imtSettlementService.generateMonthlyReport(
                    buildImtReportRequest(moduleType, request.getSettlementDate()));
        }
        throw new ResourceValidationException(
                "Monthly report not supported for module: " + moduleType.getModuleName());
    }

    private ImtReportRequest buildImtReportRequest(ModuleType moduleType, String settlementDate) {
        Long glId = glMaintenanceRepository
                .findActiveReconciliationGlsManagedUnderModuleType(moduleType.getId())
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceValidationException(
                        "No active GL Maintenance linked to module: " + moduleType.getModuleName()))
                .getId();
        String name = moduleType.getModuleName().toUpperCase().replaceAll("[_\\s]", "");
        String imtType;
        if (name.contains("MONEYGRAM")) {
            imtType = "MONEYGRAM";
        } else if (name.contains("WESTERNUNION") || name.contains("WESTERN")) {
            imtType = "WESTERN_UNION";
        } else {
            throw new ResourceValidationException(
                    "Cannot determine IMT type for module: " + moduleType.getModuleName());
        }
        return new ImtReportRequest(glId, settlementDate, imtType);
    }

}