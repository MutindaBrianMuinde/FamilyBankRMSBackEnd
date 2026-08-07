package co.ke.emtechhousee.emtr.Settlements.shared.service;

import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtPostingFileService;
import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtSettlementService;
import co.ke.emtechhousee.emtr.Settlements.kra.KraPdfGenerator;
import co.ke.emtechhousee.emtr.Settlements.kra.KraService;
import co.ke.emtechhousee.emtr.Settlements.kra.records.KraPostingFile;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ParticipantResponse;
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
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.CodeUtils;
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
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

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
    private final KraService kraService;
    private final KraPdfGenerator kraPdfGenerator;


    public Object process(SettlementProcessRequest request) throws ParseException {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            pesalinkSettlementProcessor.settlePesalink(request, moduleType);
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
        if (moduleType.getReconType().equals(ReconType.UTILITIES)) {
            var glMaintenanceIds = moduleType.getGlMaintenances().stream()
                    .filter(GlMaintenance::getStatus).map(GlMaintenance::getId)
                    .collect(Collectors.toSet());
            for (Long glMaintenanceId : glMaintenanceIds) {
                log.info("gl maintenance id {} ",glMaintenanceId.toString());
                kraService.settlement(glMaintenanceId, fromStringToDate(request.getSettlementDate()), request.getStartDate()==null?null:fromStringToDate(request.getStartDate()));
            }
            return null;
        }
        SettlementProcessor processor = processors.get(moduleType.getModuleName().toUpperCase());
        if (processor == null) {
            throw new RuntimeException("No processor found for module: " + moduleType.getModuleName());
        }
        return processor.process(request);
    }

    public Object previewSettlement(SettlementProcessRequest request, Pageable pageable) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            return pesalinkSettlementProcessor.previewReview(request, moduleType);
        }

        throw new ResourceValidationException(
                "Preview is only supported for PESALINK modules.");
    }


    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> fetchSettlementsPaged(
            SettlementProcessRequest request, Pageable pageable) {


        try {
            ModuleType moduleType = moduleTypeRepository.findById(request.getModuleTypeId())
                    .orElse(null);

            if(moduleType.getReconType().equals(ReconType.UTILITIES)) {

            }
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

            Date finalSettlementDate = settlementDate;

            Map<String, ReviewSummary> summaryMap = new HashMap<>();
            if (isPesalink && request.getSessionId() != null && finalSettlementDate != null) {
                List<ParticipantResponse> responses = pesalinkSettlementProcessor.review(
                        request.getModuleTypeId(),
                        request.getSessionId(),
                        request.getSettlementDate(),
                        moduleType);

                for (ParticipantResponse resp : responses) {
                    if (resp.getPicCode() != null && resp.getSummary() != null) {
                        String pic = resp.getPicCode();
                        summaryMap.put(CodeUtils.normalize(pic), resp.getSummary());
                        summaryMap.put(CodeUtils.stripLeadingZeros(pic), resp.getSummary());
                    }
                }
            }

            List<SettlementTransactionsDTO> dtos = page.getContent().stream()
                    .map(s -> {
                        ReviewSummary summary = null;
                        if (isPesalink) {
                            String pic;
                            if ("D".equalsIgnoreCase(s.getTransactionType())) {
                                pic = s.getOriginatorPic();
                            } else {
                                pic = (s.getReceiverPic() != null && !s.getReceiverPic().isBlank())
                                        ? s.getReceiverPic() : "70";
                            }
                            summary = summaryMap.get(CodeUtils.normalize(pic));
                        }
                        return toDto(
                                s,
                                summary != null ? summary.totalCreditAmount() : null,
                                summary != null ? summary.totalDebitAmount() : null,
                                summary != null ? summary.netSettlement() : null,
                                summary != null ? summary.totalCreditCount() : null,
                                summary != null ? summary.totalDebitCount() : null);
                    })
                    .toList();

            return new PageImpl<>(dtos, pageable, page.getTotalElements());

        } catch (ResourceValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Error fetching settlements: " + e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> searchSettlements(SettlementProcessRequest request, String search, Pageable pageable) {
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

            Map<String, ReviewSummary> summaryMap = new HashMap<>();
            if (isPesalink && request.getSessionId() != null && finalSettlementDate != null) {
                List<ParticipantResponse> responses = pesalinkSettlementProcessor.review(
                        request.getModuleTypeId(),
                        request.getSessionId(),
                        request.getSettlementDate(),
                        moduleType);

                for (ParticipantResponse resp : responses) {
                    if (resp.getPicCode() != null && resp.getSummary() != null) {
                        String pic = resp.getPicCode();
                        summaryMap.put(CodeUtils.normalize(pic), resp.getSummary());
                        summaryMap.put(CodeUtils.stripLeadingZeros(pic), resp.getSummary());
                    }
                }
            }

            List<SettlementTransactionsDTO> dtos = page.getContent().stream()
                    .map(s -> {
                        ReviewSummary summary = null;
                        if (isPesalink) {
                            String pic;
                            if ("D".equalsIgnoreCase(s.getTransactionType())) {
                                pic = s.getOriginatorPic();
                            } else {
                                pic = (s.getReceiverPic() != null && !s.getReceiverPic().isBlank())
                                        ? s.getReceiverPic() : "70";
                            }
                            summary = summaryMap.get(CodeUtils.normalize(pic));
                        }
                        return toDto(
                                s,
                                summary != null ? summary.totalCreditAmount() : null,
                                summary != null ? summary.totalDebitAmount() : null,
                                summary != null ? summary.netSettlement() : null,
                                summary != null ? summary.totalCreditCount() : null,
                                summary != null ? summary.totalDebitCount() : null);
                    })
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
        if(ReconType.UTILITIES.equals(moduleType.getReconType())) {

           for ( Long glId:moduleType.getGlMaintenances().stream().filter(GlMaintenance::getStatus).map(GlMaintenance::getId).collect(Collectors.toSet())){
               KraPostingFile postingFile = kraService.generateKRApostingFile(glId, fromStringToDate(request.getSettlementDate()),null);

               PostingFileResult   pdfBytes = null ;
               try {
                   pdfBytes = new PostingFileResult( kraPdfGenerator.generate(postingFile, fromStringToLocalDate(request.getSettlementDate())),"kra_posting.pdf",
                           "application/pdf");
               } catch (Exception e) {
                   throw new RuntimeException(e);
               };

               return pdfBytes;
           }
        }

        PostingFileGenerator generator = postingGenerators.get(moduleType.getModuleName().toUpperCase());
        if (generator == null) {
            throw new RuntimeException("No posting generator for module: " + moduleType.getModuleName());
        }

        return generator.generate(request);
    }

    public List<ParticipantResponse> getSettlementRecords(SettlementProcessRequest request, Pageable pageable) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());

        if (ReconType.PESALINK.equals(moduleType.getReconType())) {
            return pesalinkSettlementProcessor.review(request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate(), moduleType);
        }

        return null;
    }

    public ModuleType resolveAndValidateModule(Long moduleTypeId) {
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceValidationException("Invalid moduleTypeId"));
        if (!Boolean.TRUE.equals(moduleType.getStatus())) {
            throw new ResourceValidationException("Module must be active");
        }
        if (moduleType.getReconType() != ReconType.UTILITIES) {


            if (!ModuleType.ProcessType.SETTLEMENT.equals(moduleType.getProcessType())) {
                throw new ResourceValidationException(
                        "Feature only available for modules maintained for SETTLEMENTS");
            }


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

    public byte[] generatePostingFileForParticipant(SettlementProcessRequest request, String picCode) {
        ModuleType moduleType = resolveAndValidateModule(request.getModuleTypeId());
        if (!ReconType.PESALINK.equals(moduleType.getReconType())) {
            throw new ResourceValidationException("Participant file generation is only supported for PESALINK modules.");
        }
        return pesalinkSettlementProcessor.generateForParticipant(request, picCode);
    }

    private Date fromStringToDate(String date) {
        try {
            SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            formatter.setLenient(false);
            return formatter.parse(date);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid date format. Expected format: yyyy-MM-dd", e);
        }
    }

    private LocalDate fromStringToLocalDate(String date) {
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(
                    "Invalid date format. Expected format: yyyy-MM-dd", e);
        }
    }
}
