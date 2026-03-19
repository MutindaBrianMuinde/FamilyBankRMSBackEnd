package co.ke.emtechhousee.emtr.Settlements.shared.service;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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