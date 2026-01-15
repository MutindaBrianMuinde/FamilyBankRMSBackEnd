package co.ke.emtechhousee.emtr.ChargeIdentifier.Services;

import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Date;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChargeIdentifierService {

    private final ChargeIdentifierRepository chargeIdentifierRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ObjectMapper objectMapper;


    public ChargeIdentifier create(ChargeIdentifierRequestDTO req) throws Exception {

        ModuleType moduleType = moduleTypeRepo.findById(req.getModuleTypeId())
                .orElseThrow(() -> new RuntimeException("ModuleType not found"));
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(req.getGlMaintananceId())
                .orElseThrow(() -> new RuntimeException("GlMaintenance not found"));

        String conditionsJson = buildConditions(req);

        ChargeIdentifier identifier = ChargeIdentifier.builder()
                .moduleType(moduleType)
                .glMaintenance(glMaintenance)
                .sourceType(req.getSourceType())
                .identificationType(req.getIdentificationType())
                .conditions(conditionsJson)
                .build();

        return chargeIdentifierRepo.save(identifier);
    }

    private String buildConditions(ChargeIdentifierRequestDTO req) throws Exception {

        ObjectNode root = objectMapper.createObjectNode();

        switch (req.getIdentificationType()) {

            case COLUMN_MATCH -> {
                if (req.getRules() == null || req.getRules().isEmpty()) {
                    throw new RuntimeException("Rules are required for COLUMN_MATCH");
                }

                root.put("priority", req.getPriority() != null ? req.getPriority() : 1);
                root.put("matchType", "ALL");
                root.set("rules", objectMapper.valueToTree(req.getRules()));
            }

            case GROUP_AMOUNT -> {
                if (req.getGroupBy() == null || req.getAmountField() == null) {
                    throw new RuntimeException("groupBy and amountField are required for GROUP_AMOUNT");
                }

                root.put("groupBy", req.getGroupBy());
                root.put("amountField", req.getAmountField());
                root.put("mainSelection", "MAX");
                root.put("restAreCharges", true);
            }
        }

        return objectMapper.writeValueAsString(root);
    }


    public boolean existsForGlAndSource(Long glMaintenanceId, SourceType sourceType) {
        return chargeIdentifierRepo.existsByGlMaintenance_IdAndSourceType(glMaintenanceId, sourceType);
    }
}