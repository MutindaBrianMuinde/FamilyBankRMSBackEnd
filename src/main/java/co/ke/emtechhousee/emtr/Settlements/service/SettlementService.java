package co.ke.emtechhousee.emtr.Settlements.service; 

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Settlements.Interface.*;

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
    public Page<Settlements> fetchSettlementsPaged(SettlementProcessRequest request, Pageable pageable)
    {        
 
        try {
            Long moduleTypeId = request.getModuleTypeId();
            String settlementDateStr = request.getSettlementDate();

           
            // Parse date
            Date settlementDate = null;
            if (settlementDateStr != null) {
                settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                        .parse(settlementDateStr);
            }

            // Both filters
            return settlementRepository.findByModuleAndDate(
                    moduleTypeId, settlementDate, pageable);

        } catch (Exception e) {
            throw new RuntimeException("Error fetching settlements: " + e.getMessage(), e);
        }
    }
}