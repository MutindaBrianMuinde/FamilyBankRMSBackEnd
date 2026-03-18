package co.ke.emtechhousee.emtr.Settlements.service; 

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Settlements.Interface.SettlementProcessor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class SettlementService {

    private final Map<String, SettlementProcessor> processors;
    private final ModuleTypeRepo moduleTypeRepository;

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
}