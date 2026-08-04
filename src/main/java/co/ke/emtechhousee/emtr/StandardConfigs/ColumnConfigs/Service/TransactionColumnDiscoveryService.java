package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Service;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Models.Column;
import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Repository.ColumnRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionColumnDiscoveryService {

    private final ColumnRepository columnRepository;

    // Fields to exclude (Technical fields that shouldn't be mapped by users)
    private final Set<String> EXCLUDED_FIELDS = Set.of(
            "id", "glMaintenance", "createdAt", "updatedAt", "createdBy",
            "updatedBy", "matchDate", "matchStatus", "serialVersionUID"
    );

    @Transactional
    public void scanAndPopulateColumns() {
        log.info("--- Starting Transaction Column Discovery ---");

        // 1. Get all fields from the Transactions class using Reflection
        Field[] fields = Transactions.class.getDeclaredFields();

        int newColumnsCount = 0;

        for (Field field : fields) {
            String fieldName = field.getName();

            // 2. Skip static fields, final fields, or excluded fields
            if (Modifier.isStatic(field.getModifiers()) ||
                    Modifier.isFinal(field.getModifiers()) ||
                    EXCLUDED_FIELDS.contains(fieldName)) {
                continue;
            }

            // 3. Check if column already exists in DB
            if (!columnRepository.existsByColumnName(fieldName)) {
                createColumnFromField(field);
                newColumnsCount++;
            }
        }

        log.info("--- Discovery Complete. Added {} new columns. ---", newColumnsCount);
    }

    private void createColumnFromField(Field field) {
        String fieldName = field.getName();
        String simpleType = determineSimpleType(field.getType());
        String formattedHeader = formatHeaderName(fieldName);

        Column newColumn = Column.builder()
                .columnName(fieldName)
                .headerName(formattedHeader) // Generates "Tran Amount" from "tranAmount"
                .dataType(simpleType)
                .status(true)
                .createdBy("SYSTEM_STARTUP")
                .build();

        columnRepository.save(newColumn);
        log.debug("Auto-populated column: {} ({})", fieldName, simpleType);
    }

    private String determineSimpleType(Class<?> type) {
        if (type.equals(BigDecimal.class) || type.equals(Double.class) ||
                type.equals(Integer.class) || type.equals(Long.class)) {
            return "NUMBER";
        } else if (type.equals(Date.class) || type.equals(java.time.LocalDateTime.class)) {
            return "DATE";
        } else {
            return "STRING";
        }
    }

    private String formatHeaderName(String camelCase) {
        if (camelCase == null || camelCase.isEmpty()) return "";

        // Split by uppercase letters
        String[] words = camelCase.split("(?=[A-Z])");
        StringBuilder header = new StringBuilder();

        for (String word : words) {
            if (header.length() > 0) header.append(" ");
            // Capitalize first letter
            header.append(word.substring(0, 1).toUpperCase())
                    .append(word.substring(1));
        }
        return header.toString();
    }
}