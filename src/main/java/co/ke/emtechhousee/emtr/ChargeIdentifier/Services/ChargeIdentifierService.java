package co.ke.emtechhousee.emtr.ChargeIdentifier.Services;

import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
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

            case GROUP_AMOUNT -> {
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
                case COLUMN_MATCH -> applyColumnMatch(transactions, identifier);
                case GROUP_AMOUNT -> applyGroupAmount(transactions, identifier);
            }
        }
    }

    private void applyColumnMatch(List<Transactions> transactions, ChargeIdentifier identifier) {
        JsonNode root;
        try {
            root = objectMapper.readTree(identifier.getConditions());
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: invalid JSON conditions", e
            );
        }

        JsonNode columnNode = root.get("column");
        if (columnNode == null || columnNode.isNull() || columnNode.asText().isBlank()) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: missing or empty 'column'"
            );
        }
        String column = columnNode.asText();

        JsonNode operatorNode = root.get("operator");
        if (operatorNode == null || operatorNode.isNull() || operatorNode.asText().isBlank()) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: missing 'operator'"
            );
        }

        Operator operator;
        try {
            operator = Operator.valueOf(operatorNode.asText());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: invalid operator '"
                            + operatorNode.asText() + "'"
            );
        }

        JsonNode valueNode = root.get("value");
        Object expectedValue = (valueNode != null && !valueNode.isNull())
                ? valueNode.asText()
                : null;

        JsonNode statusNode = root.get("status");
        if (statusNode == null || statusNode.isNull() || statusNode.asText().isBlank()) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: missing 'status'"
            );
        }
        String status = statusNode.asText();

        for (Transactions tx : transactions) {
            if (status.equalsIgnoreCase(tx.getStatus())) {
                continue;
            }

            Object actualValue;
            try {
                actualValue = getFieldValue(tx, column);
            } catch (Exception e) {
                throw new IllegalStateException(
                        "Charge Identifier not properly configured: column '"
                                + column + "' does not exist on Transactions"
                );
            }

            if (evaluateRule(actualValue, operator, expectedValue)) {
                tx.setStatus(status);
                tx.setIsExcludedInRecon(true);
            }
        }
    }


    private void applyGroupAmount(List<Transactions> transactions, ChargeIdentifier identifier) {
        JsonNode root;
        try {
            root = objectMapper.readTree(identifier.getConditions());
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: invalid JSON conditions", e
            );
        }

        JsonNode columnNode = root.get("column");
        if (columnNode == null || columnNode.isNull() || columnNode.asText().isBlank()) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: missing or empty 'column' in conditions"
            );
        }

        String groupBy = columnNode.asText();

        JsonNode statusNode = root.get("status");
        if (statusNode == null || statusNode.isNull() || statusNode.asText().isBlank()) {
            throw new IllegalStateException(
                    "Charge Identifier not properly configured: missing 'status'"
            );
        }

        String status = statusNode.asText();

        Map<String, List<Transactions>> grouped =
                transactions.stream()
                        .collect(Collectors.groupingBy(tx -> {

                            Object fieldValue;
                            try {
                                fieldValue = getFieldValue(tx, groupBy);
                            } catch (Exception e) {
                                throw new IllegalStateException(
                                        "Charge Identifier not properly configured: invalid column '" +
                                                groupBy + "'"
                                );
                            }

                            return normalizeGroupKey(fieldValue);
                        }));

        for (List<Transactions> group : grouped.values()) {
            if (group.size() <= 1) continue;

            Transactions main = group.stream()
                    .max(Comparator.comparing(tx -> (BigDecimal) tx.getTranAmount()))
                    .orElse(null);

            for (Transactions tx : group) {
                if (!tx.equals(main)) {
                    tx.setStatus(status);
                    tx.setIsExcludedInRecon(true);
                }
            }
        }
    }
    private String normalizeGroupKey(Object value) {
        if (value == null) {
            return "NULL";
        }
        if (value instanceof char[]) {
            return new String((char[]) value);
        }
        return value.toString();
    }


    private boolean evaluateRule(Object actual, Operator operator, Object expected) {
        if (operator == Operator.EMPTY) {
            return actual == null || actual.toString().trim().isEmpty();
        }
        if (operator == Operator.NOT_EMPTY) {
            return actual != null && !actual.toString().trim().isEmpty();
        }
        if (actual == null) {
            return false;
        }
        if (actual instanceof Number && isNumeric(expected)) {
            BigDecimal actualNum = new BigDecimal(actual.toString());
            BigDecimal expectedNum = new BigDecimal(expected.toString());

            return switch (operator) {
                case EQUALS -> actualNum.compareTo(expectedNum) == 0;
                case NOT_EQUALS -> actualNum.compareTo(expectedNum) != 0;
                default -> false;
            };
        }
        String actualStr = actual.toString().toLowerCase();
        String expectedStr = expected != null ? expected.toString().toLowerCase() : "";
        return switch (operator) {
            case EQUALS -> actualStr.equals(expectedStr);
            case NOT_EQUALS -> !actualStr.equals(expectedStr);
            case CONTAINS -> actualStr.contains(expectedStr);
            case NOT_CONTAINS -> !actualStr.contains(expectedStr);
            case MATCH_REGEX -> actualStr.matches(expectedStr);
            case NOT_MATCH_REGEX -> !actualStr.matches(expectedStr);
            default -> false;
        };
    }

    private boolean isNumeric(Object value) {
        if (value == null) return false;
        try {
            new BigDecimal(value.toString());
            return true;
        } catch (Exception e) {
            return false;
        }
    }



}