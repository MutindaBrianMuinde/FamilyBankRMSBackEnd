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
import com.fasterxml.jackson.core.JsonProcessingException;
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

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(req.getGlMaintenanceId())
                .orElseThrow(() -> new RuntimeException("GlMaintenance not found"));

        String conditionsJson = buildConditions(req);

        ChargeIdentifier identifier = ChargeIdentifier.builder()
                .glMaintenance(glMaintenance)
                .sourceType(req.getSourceType())
                .identificationType(req.getIdentificationType())
                .conditions(conditionsJson)
                .build();

        return chargeIdentifierRepo.save(identifier);
    }

    private String buildConditions(ChargeIdentifierRequestDTO req) {

        if (req.getConditions() == null || req.getConditions().isEmpty()) {
            throw new IllegalArgumentException("Conditions are required");
        }

        ObjectNode root = objectMapper.createObjectNode();

        switch (req.getIdentificationType()) {

            case COLUMN_MATCH -> {
                validateRequired(req.getConditions(), "column", "operator", "value");
                root.setAll(objectMapper.convertValue(req.getConditions(), ObjectNode.class));
            }

            case GROUPING -> {
                validateRequired(req.getConditions(), "column");
                root.setAll(objectMapper.convertValue(req.getConditions(), ObjectNode.class));
            }

            default -> throw new IllegalArgumentException(
                    "Unsupported identification type: " + req.getIdentificationType()
            );
        }

        try {
            return objectMapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize charge identifier conditions", e);
        }
    }

    private void validateRequired(Map<String, Object> map, String... keys) {
        for (String key : keys) {
            if (!map.containsKey(key) || map.get(key) == null) {
                throw new IllegalArgumentException(
                        "Missing required condition field: " + key
                );
            }
        }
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

                case GROUPING ->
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

            case EQUALS -> equalsSmart(actual, expectedValue);

            case NOT_EQUALS -> !equalsSmart(actual, expectedValue);

            case CONTAINS -> actual != null && actual.contains(expectedValue);

            case NOT_CONTAINS -> actual == null || !actual.contains(expectedValue);

            case EMPTY -> actual == null || actual.isBlank();

            case NOT_EMPTY -> actual != null && !actual.isBlank();

            case MATCH_REGEX -> actual != null && actual.matches(expectedValue);

            case NOT_MATCH_REGEX -> actual == null || !actual.matches(expectedValue);
        };
    }

    private boolean equalsSmart(Object actual, Object expected) {

        if (actual == null || expected == null) {
            return false;
        }

        if (actual instanceof Number && expected instanceof Number) {
            BigDecimal a = new BigDecimal(actual.toString());
            BigDecimal b = new BigDecimal(expected.toString());
            return a.compareTo(b) == 0;
        }

        return Objects.equals(actual, expected);
    }


}