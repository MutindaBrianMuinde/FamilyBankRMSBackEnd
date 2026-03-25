package co.ke.emtechhousee.emtr.Settlements.service; 

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Settlements.Interface.*;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.io.*;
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

    public SettlementProcessResponse process(SettlementProcessRequest request) {

        ModuleType moduleType = moduleTypeRepository.findById(request.getModuleTypeId())
        .orElseThrow(() -> new RuntimeException("Invalid moduleTypeId"));

        if (!Boolean.TRUE.equals(moduleType.getStatus())) {
            throw new ResourceValidationException("Module must be active");
        }

        if (!ModuleType.ProcessType.SETTLEMENT.equals(moduleType.getProcessType())){
            throw new ResourceValidationException("Feature only available for modules maintained for SETTLEMENTS");
        }

        if(ReconType.PESALINK.equals(moduleType.getReconType())) {
//            pesalinkSettlementService.process(request, moduleType);
            return null;
        }

        String moduleName = moduleType.getModuleName();

        SettlementProcessor processor = processors.get(moduleName.toUpperCase());

        if (processor == null) {
            throw new RuntimeException("No processor found for module: " + moduleName);
        }

        return processor.process(request);
    }

    public byte[] generatePostingFile(SettlementProcessRequest request) {

        ModuleType moduleType = moduleTypeRepository.findById(request.getModuleTypeId())
                .orElseThrow(() -> new RuntimeException("Invalid moduleTypeId"));

        String moduleName = moduleType.getModuleName().toUpperCase();

        PostingFileGenerator generator = postingGenerators.get(moduleName);

        if (generator == null) {
            throw new RuntimeException("No posting generator for module: " + moduleName);
        }

        return generator.generate(request);
    }

   
    @Transactional(readOnly = true)
    public Page<SettlementTransactionsDTO> fetchSettlementsPaged(SettlementProcessRequest request, Pageable pageable) {

        try {
            Long moduleTypeId = request.getModuleTypeId();
            String settlementDateStr = request.getSettlementDate();

            Date settlementDate = null;
            if (settlementDateStr != null) {
                settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                        .parse(settlementDateStr);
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

        } catch (Exception e) {
            throw new RuntimeException("Error fetching settlements: " + e.getMessage(), e);
        }
    }
}