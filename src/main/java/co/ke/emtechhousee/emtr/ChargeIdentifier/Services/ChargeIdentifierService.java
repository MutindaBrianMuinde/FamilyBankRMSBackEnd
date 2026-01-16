package co.ke.emtechhousee.emtr.ChargeIdentifier.Services;

import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.CONSTANTS;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

import static io.hypersistence.utils.common.ReflectionUtils.getFieldValue;

@Service
@RequiredArgsConstructor
@Slf4j
public class ChargeIdentifierService {

    private final ChargeIdentifierRepository chargeIdentifierRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ObjectMapper objectMapper;


    public ChargeIdentifier create(ChargeIdentifierRequestDTO req) throws Exception {

//        ModuleType moduleType = moduleTypeRepo.findById(req.getModuleTypeId())
//                .orElseThrow(() -> new RuntimeException("ModuleType not found"));
//        GlMaintenance glMaintenance = glMaintenanceRepository.findById(req.getGlMaintananceId())
//                .orElseThrow(() -> new RuntimeException("GlMaintenance not found"));

        String conditionsJson = buildConditions(req);

        ChargeIdentifier identifier = ChargeIdentifier.builder()
//                .moduleType(moduleType)
//                .glMaintenance(glMaintenance)
                .sourceType(req.getSourceType())
                .identificationType(req.getIdentificationType())
                .conditions(conditionsJson)
                .build();

        return chargeIdentifierRepo.save(identifier);
    }

    private String buildConditions(ChargeIdentifierRequestDTO req) throws Exception {

        ObjectNode root = objectMapper.createObjectNode();

        switch (req.getIdentificationType()) {

//            case COLUMN_MATCH -> {
//                if (req.getRules() == null || req.getRules().isEmpty()) {
//                    throw new RuntimeException("Rules are required for COLUMN_MATCH");
//                }
//
//                root.put("priority", req.getPriority() != null ? req.getPriority() : 1);
//                root.put("matchType", "ALL");
//                root.set("rules", objectMapper.valueToTree(req.getRules()));
//            }

//            case GROUP_AMOUNT -> {
//                if (req.getGroupBy() == null || req.getAmountField() == null) {
//                    throw new RuntimeException("groupBy and amountField are required for GROUP_AMOUNT");
//                }
//
//                root.put("groupBy", req.getGroupBy());
//                root.put("amountField", req.getAmountField());
//                root.put("mainSelection", "MAX");
//                root.put("restAreCharges", true);
//            }
        }

        return objectMapper.writeValueAsString(root);
    }


    public boolean existsForGlAndSource(Long glMaintenanceId, SourceType sourceType) {
        return chargeIdentifierRepo.existsByGlMaintenance_IdAndSourceType(glMaintenanceId, sourceType);
    }

    public void identifyCharges(
            List<Transactions> transactions,
            List<ChargeIdentifier> identifiers) throws Exception {

        for (ChargeIdentifier identifier : identifiers) {

            switch (identifier.getIdentificationType()) {

                case COLUMN_MATCH ->
                        applyColumnMatch(transactions, identifier);

                case GROUP_AMOUNT ->
                        applyGroupAmount(transactions, identifier);
            }
        }
    }

    private void applyColumnMatch(
            List<Transactions> transactions,
            ChargeIdentifier identifier) throws Exception {

        JsonNode root = objectMapper.readTree(identifier.getConditions());
        JsonNode rules = root.get("rules");

        for (Transactions tx : transactions) {

            if (CONSTANTS.CHARGE.equals(tx.getStatus())) {
                continue;
            }

            boolean matchesAll = true;

            for (JsonNode rule : rules) {

                String field = rule.get("field").asText();
                Operator operator = Operator.valueOf(rule.get("operator").asText());
                String value = rule.has("value") ? rule.get("value").asText() : null;

                Object fieldValue = getFieldValue(tx, field);

                if (!evaluateRule(fieldValue, operator, value)) {
                    matchesAll = false;
                    break;
                }
            }

            if (matchesAll) {
                tx.setStatus(CONSTANTS.CHARGE);
            }
        }
    }
    private void applyGroupAmount(
            List<Transactions> transactions,
            ChargeIdentifier identifier) throws Exception {

        JsonNode root = objectMapper.readTree(identifier.getConditions());

        String groupBy = root.get("groupBy").asText();
        String amountField = root.get("amountField").asText();

        Map<String, List<Transactions>> grouped =
                transactions.stream()
                        .collect(Collectors.groupingBy(
                                tx -> String.valueOf(getFieldValue(tx, groupBy))
                        ));

        for (List<Transactions> group : grouped.values()) {

            if (group.size() <= 1) continue;

            Transactions main = group.stream()
                    .max(Comparator.comparing(
                            tx -> (BigDecimal) getFieldValue(tx, amountField)
                    ))
                    .orElse(null);

            for (Transactions tx : group) {
                if (!tx.equals(main)) {
                    tx.setStatus(CONSTANTS.CHARGE);
                }
            }
        }
    }
    private boolean evaluateRule(
            Object fieldValue,
            Operator operator,
            String expectedValue) {

        String actual = fieldValue != null ? fieldValue.toString() : null;

        return switch (operator) {

            case EQUALS ->
                    Objects.equals(actual, expectedValue);

            case NOT_EQUALS ->
                    !Objects.equals(actual, expectedValue);

            case CONTAINS ->
                    actual != null && actual.contains(expectedValue);

            case NOT_CONTAINS ->
                    actual == null || !actual.contains(expectedValue);

            case EMPTY ->
                    actual == null || actual.isBlank();

            case NOT_EMPTY ->
                    actual != null && !actual.isBlank();

            case MATCH_REGEX ->
                    actual != null && actual.matches(expectedValue);

            case NOT_MATCH_REGEX ->
                    actual == null || !actual.matches(expectedValue);
        };
    }


}