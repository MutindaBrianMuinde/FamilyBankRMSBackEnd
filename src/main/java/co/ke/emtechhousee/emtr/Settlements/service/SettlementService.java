package co.ke.emtechhousee.emtr.Settlements.service;

import co.ke.emtechhousee.emtr.Settlements.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewSummary;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.processors.PesalinkSettlementProcessor;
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
import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class SettlementService {

    private final Map<String, SettlementProcessor> processors;
    private final Map<String, PostingFileGenerator> postingGenerators;
    private final ModuleTypeRepo moduleTypeRepository;
    private final SettlementRepository settlementRepository;
    private final PesalinkSettlementProcessor pesalinkSettlementProcessor;

    public Object process(SettlementProcessRequest request) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            pesalinkSettlementProcessor.save(request, moduleType);
            return null;
        }

        SettlementProcessor processor = processors.get(moduleType.getModuleName().toUpperCase());
        if (processor == null) {
            throw new RuntimeException("No processor found for module: " + moduleType.getModuleName());
        }
        return processor.process(request);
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
                    moduleTypeId, settlementDate, pageable);

            // Convert to DTO
            return page.map(s -> SettlementTransactionsDTO.builder()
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
                    .moduleTypeId(s.getModuleType().getId())
                    .moduleName(s.getModuleType().getModuleName())
                    .glName(s.getGlMaintenance().getGlName())
                    .glMaintenanceId(s.getGlMaintenance().getId())
                    .build()
            );

            if (!isPesalink) {
                return page.map(s -> toDto(s, null, null, null, null, null));
            }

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

    public Object generatePostingFile(SettlementProcessRequest request) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            Date parsedDate = pesalinkSettlementProcessor
                    .parseSettlementDate(request.getSettlementDate());
            return pesalinkSettlementProcessor.buildAllRows(
                    moduleType.getId(), request.getSessionId(),
                    request.getSettlementDate(), parsedDate, moduleType);
        }

        PostingFileGenerator generator = postingGenerators.get(
                moduleType.getModuleName().toUpperCase());
        if (generator == null) {
            throw new RuntimeException("No posting generator for module: " + moduleType.getModuleName());
        }
        return generator.generate(request);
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
                .moduleTypeId(s.getModuleType().getId())
                .glMaintenanceId(s.getGlMaintenance().getId())
                .totalCredits(totalCredits)
                .totalDebits(totalDebits)
                .netSettlement(netSettlement)
                .totalCreditCount(totalCreditCount)
                .totalDebitCount(totalDebitCount)
                .build();
    }
}