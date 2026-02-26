// HttumTransactionProcessor.java - FULL CLASS
package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.GlEntryConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.NarrationConfig;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionParticular;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class HttumTransactionProcessor {

    private final HttumConfigService httumConfigService;

    /**
     * Process a MAIN transaction using the approved HTTUM configuration
     * This is backward compatible - defaults to MAIN category and determines source from transaction
     */
    public TransactionHeader processTransaction(Transactions transaction) {
        HttumConfig.TransactionCategory category = HttumConfig.TransactionCategory.MAIN;
        HttumConfig.SourceAccountType sourceType = determineSourceType(transaction);
        return processTransaction(transaction, category, sourceType);
    }

    /**
     * Process a transaction using the approved HTTUM configuration for the specified category
     * Automatically determines source type from transaction
     * @param transaction The transaction to process
     * @param category The transaction category (MAIN or CHARGE)
     * @return The processed transaction header with particulars
     */
    public TransactionHeader processTransaction(Transactions transaction, HttumConfig.TransactionCategory category) {
        HttumConfig.SourceAccountType sourceType = determineSourceType(transaction);
        return processTransaction(transaction, category, sourceType);
    }

    /**
     * Process a transaction with explicit category and source type
     * @param transaction The transaction to process
     * @param category The transaction category (MAIN or CHARGE)
     * @param sourceType The source type (CORE or DESTINATION)
     * @return The processed transaction header with particulars
     */
    public TransactionHeader processTransaction(Transactions transaction,
                                                HttumConfig.TransactionCategory category,
                                                HttumConfig.SourceAccountType sourceType) {
        log.info("Processing transaction {} with category: {} and source: {}",
                transaction.getId(), category, sourceType);

        // Get approved config for this transaction's module, category, AND source type
        HttumConfig config = httumConfigService.getApprovedConfigForModule(
                transaction.getGlMaintenance().getModuleType().getId(), category, sourceType);

        if (config == null) {
            throw new IllegalStateException(
                    String.format("No approved HTTUM configuration found for module: %s, category: %s, source: %s",
                            transaction.getGlMaintenance().getModuleType().getModuleName(),
                            category,
                            sourceType));
        }

        // Validate that the transaction source matches the config source
        validateSourceTypeMatch(transaction, config);

        TransactionHeader header = createTransactionHeader(transaction, category);
        List<TransactionParticular> particulars =
                createTransactionParticulars(transaction, config);

        header.setParticulars(particulars);

        log.info("Successfully processed transaction {} as {} {} with {} particulars",
                transaction.getId(), sourceType, category, particulars.size());

        return header;
    }

    /**
     * Determine transaction category based on status field
     * If status is "CHARGE", use CHARGE category, otherwise use MAIN
     */
    public HttumConfig.TransactionCategory determineTransactionCategory(Transactions transaction) {
        if (transaction.getStatus() != null &&
                transaction.getStatus().equalsIgnoreCase("CHARGE")) {
            log.info("Transaction {} identified as CHARGE based on status", transaction.getId());
            return HttumConfig.TransactionCategory.CHARGE;
        }
        log.info("Transaction {} identified as MAIN (status: {})",
                transaction.getId(), transaction.getStatus());
        return HttumConfig.TransactionCategory.MAIN;
    }

    /**
     * Determine source type from transaction's source field
     * Maps SourceType enum to HttumConfig.SourceAccountType
     */
    public HttumConfig.SourceAccountType determineSourceType(Transactions transaction) {
        if (transaction.getSource() == null) {
            log.warn("Transaction {} has null source, defaulting to CORE", transaction.getId());
            return HttumConfig.SourceAccountType.CORE;
        }

        SourceType source = transaction.getSource();

        // Direct mapping from SourceType enum to SourceAccountType enum
        if (source == SourceType.SOURCE) {
            return HttumConfig.SourceAccountType.CORE;
        } else if (source == SourceType.DESTINATION) {
            return HttumConfig.SourceAccountType.DESTINATION;
        }

        // Default to CORE for any unexpected values
        log.warn("Unknown source type: {} for transaction {}, defaulting to CORE",
                source, transaction.getId());
        return HttumConfig.SourceAccountType.CORE;
    }

    /**
     * Validate that the transaction's source matches the configuration's source type
     */
    private void validateSourceTypeMatch(Transactions transaction, HttumConfig config) {
        HttumConfig.SourceAccountType transactionSourceType = determineSourceType(transaction);

        if (transactionSourceType != config.getSourceType()) {
            throw new IllegalStateException(
                    String.format("Transaction source type mismatch. Transaction has source: %s (mapped to %s), but config requires: %s",
                            transaction.getSource(),
                            transactionSourceType,
                            config.getSourceType()));
        }

        log.debug("Source type validation passed: Transaction source {} matches config source {}",
                transactionSourceType, config.getSourceType());
    }

    /**
     * Smart process - automatically determines category and source type
     * Use this method when you want automatic detection
     */
    public TransactionHeader processTransactionAuto(Transactions transaction) {
        HttumConfig.TransactionCategory category = determineTransactionCategory(transaction);
        HttumConfig.SourceAccountType sourceType = determineSourceType(transaction);

        log.info("Auto-detected transaction category: {} and source: {} for transaction: {}",
                category, sourceType, transaction.getTranId());

        return processTransaction(transaction, category, sourceType);
    }

    private String getUserEmail() {
        try {
            return ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
        } catch (Exception e) {
            return "anonymous";
        }
    }

    private TransactionHeader createTransactionHeader(Transactions transaction, HttumConfig.TransactionCategory category) {
        String userEmail = getUserEmail();

        TransactionHeader header = new TransactionHeader();
        String headerKey = buildHeaderKey(transaction);
        header.setRrn(headerKey);
        header.setReconType(transaction.getGlMaintenance().getModuleType().getModuleName());
        header.setStatus("PENDING");
        header.setReconDate(transaction.getReconDate());

        // Use charge amount if it's a charge transaction and chargeAmount field exists,
        // otherwise use main amount
        BigDecimal amount = transaction.getTranAmount();
        if (category == HttumConfig.TransactionCategory.CHARGE) {
            // Try to get charge amount if the field exists
            try {
                Field chargeAmountField = Transactions.class.getDeclaredField("chargeAmount");
                chargeAmountField.setAccessible(true);
                BigDecimal chargeAmount = (BigDecimal) chargeAmountField.get(transaction);
                if (chargeAmount != null) {
                    amount = chargeAmount;
                }
            } catch (NoSuchFieldException | IllegalAccessException e) {
                log.warn("chargeAmount field not found or not accessible, using tranAmount");
            }
        }

        header.setAmount(amount);
        header.setEnteredBy(userEmail);
        header.setEnteredDate(new Date());
        header.setTranDate(transaction.getTranDate());
        header.setTranId(transaction.getTranId());
        header.setBankId(transaction.getBranch());
        header.setAccount(getCustomerAccount(transaction, null)); // Will be set based on config

        return header;
    }

    private String buildHeaderKey(Transactions transaction) {
        return transaction.getId() + "_" + transaction.getRrn();
    }

    private List<TransactionParticular> createTransactionParticulars(
            Transactions transaction, HttumConfig config) {

        List<TransactionParticular> particulars = new ArrayList<>();

        // Sort GL entries by order
        List<GlEntryConfig> sortedEntries = config.getGlEntryConfigs().stream()
                .sorted((a, b) -> a.getEntryOrder().compareTo(b.getEntryOrder()))
                .toList();

        for (GlEntryConfig glEntry : sortedEntries) {
            TransactionParticular particular = new TransactionParticular();

            // Set account based on account type
            String account = getAccountForEntry(transaction, config, glEntry);
            particular.setForAcid(account);

            // Set transaction type (D for Debit, C for Credit)
            particular.setTranType(glEntry.getEntryType() == GlEntryConfig.EntryType.DEBIT ? "D" : "C");

            // Calculate amount based on amount source
            BigDecimal amount = calculateAmount(transaction, glEntry, config.getTransactionCategory());
            particular.setAmount(amount);

            // Build narration
            String narration = buildNarration(transaction, glEntry.getNarrationConfig());
            particular.setNarration(narration);

            // Set other fields
            particular.setAccCurrency(transaction.getAccountCurrency());
            particular.setSolId(transaction.getSolId());
            particular.setValueDate(transaction.getValueDate() != null ?
                    transaction.getValueDate().toString() : null);
            String headerKey = buildHeaderKey(transaction);
            particular.setHeaderFK(headerKey);
            particular.setInstrumentNo(glEntry.getInstrumentNo());
            particular.setSourceCode(config.getSourceCode());
            particular.setUploadStat(config.getUploadStat());
            particular.setCcyCd(config.getCcyCd());
            particular.setTxnCode(config.getTxnCode());

            particulars.add(particular);

        }

        // Validate that debits equal credits
        validateBalance(particulars);

        return particulars;
    }

    private String getAccountForEntry(Transactions transaction, HttumConfig config, GlEntryConfig glEntry) {
        if (glEntry.getAccountType() == HttumConfig.AccountType.CORE) {
            // Use GL account (solId)
            return transaction.getGlAccount() != null ? transaction.getGlAccount() : transaction.getSolId();
        } else {
            // Use customer account from configured column
            return getCustomerAccount(transaction, config);
        }
    }

    private String getCustomerAccount(Transactions transaction, HttumConfig config) {
        if (config == null) {
            return transaction.getCustomerAccount(); // Default
        }

        String columnName = config.getCustomerAccountColumn();
        try {
            Field field = Transactions.class.getDeclaredField(columnName);
            field.setAccessible(true);
            Object value = field.get(transaction);
            return value != null ? value.toString() : null;
        } catch (NoSuchFieldException | IllegalAccessException e) {
            log.error("Error accessing customer account column: {}", columnName, e);
            return transaction.getCustomerAccount(); // Fallback to default
        }
    }

    private BigDecimal calculateAmount(Transactions transaction, GlEntryConfig glEntry, HttumConfig.TransactionCategory category) {
        // Get the base amount depending on transaction category
        BigDecimal mainAmount = transaction.getTranAmount() != null ?
                transaction.getTranAmount() : BigDecimal.ZERO;

        // Convert to absolute value to ensure positive amounts
        mainAmount = mainAmount.abs();

        // Try to get charge amount if it's a CHARGE transaction
        if (category == HttumConfig.TransactionCategory.CHARGE) {
            try {
                Field chargeAmountField = Transactions.class.getDeclaredField("chargeAmount");
                chargeAmountField.setAccessible(true);
                BigDecimal chargeAmount = (BigDecimal) chargeAmountField.get(transaction);
                if (chargeAmount != null) {
                    mainAmount = chargeAmount.abs(); // Use absolute value
                }
            } catch (NoSuchFieldException | IllegalAccessException e) {
                log.warn("chargeAmount field not found, using tranAmount for CHARGE category");
            }
        }

        BigDecimal calculatedAmount;
        switch (glEntry.getAmountSource()) {
            case MAIN_AMOUNT:
                calculatedAmount = mainAmount;
                break;

            case PERCENTAGE:
                if (glEntry.getPercentageValue() == null) {
                    throw new IllegalStateException("Percentage value not configured for entry order: " +
                            glEntry.getEntryOrder());
                }
                calculatedAmount = mainAmount.multiply(glEntry.getPercentageValue())
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                break;

            case FIXED:
                if (glEntry.getFixedAmount() == null) {
                    throw new IllegalStateException("Fixed amount not configured for entry order: " +
                            glEntry.getEntryOrder());
                }
                calculatedAmount = glEntry.getFixedAmount().abs(); // Use absolute value
                break;

            case COLUMN:
                if (glEntry.getAmountColumn() == null) {
                    throw new IllegalStateException("Amount column not configured for entry order: " +
                            glEntry.getEntryOrder());
                }
                calculatedAmount = getAmountFromColumn(transaction, glEntry.getAmountColumn());
                break;

            default:
                throw new IllegalStateException("Unknown amount source: " + glEntry.getAmountSource());
        }

        // Ensure the final calculated amount is always positive
        return calculatedAmount.abs();
    }

    private BigDecimal getAmountFromColumn(Transactions transaction, String columnName) {
        try {
            Field field = Transactions.class.getDeclaredField(columnName);
            field.setAccessible(true);
            Object value = field.get(transaction);

            if (value == null) {
                return BigDecimal.ZERO;
            }

            BigDecimal amount;
            if (value instanceof BigDecimal) {
                amount = (BigDecimal) value;
            } else if (value instanceof Number) {
                amount = new BigDecimal(value.toString());
            } else {
                amount = new BigDecimal(value.toString());
            }

            return amount.abs();
        } catch (NoSuchFieldException | IllegalAccessException | NumberFormatException e) {
            log.error("Error accessing amount column: {}", columnName, e);
            return BigDecimal.ZERO;
        }
    }

    private String buildNarration(Transactions transaction, NarrationConfig narrationConfig) {
        if (narrationConfig == null) {
            return "Transaction: " + transaction.getTranId();
        }

        String columnValue = null;
        if (narrationConfig.getUseColumn() && narrationConfig.getColumnName() != null) {
            columnValue = getColumnValue(transaction, narrationConfig.getColumnName());
            columnValue = trimTo30Characters(columnValue);
        }

        return narrationConfig.buildNarration(columnValue);
    }

    private String getColumnValue(Transactions transaction, String columnName) {
        try {
            Field field = Transactions.class.getDeclaredField(columnName);
            field.setAccessible(true);
            Object value = field.get(transaction);
            return value != null ? value.toString() : "";
        } catch (NoSuchFieldException | IllegalAccessException e) {
            log.error("Error accessing column for narration: {}", columnName, e);
            return "";
        }
    }

    private String trimTo30Characters(String input) {
        if (input == null) {
            return null;
        }
        String cleaned = input.trim();
        // Remove special characters, keep only alphanumeric and spaces
        cleaned = cleaned.replaceAll("[^a-zA-Z0-9 ]", "");
        // Limit to 20 characters
        if (cleaned.length() > 20) {
            cleaned = cleaned.substring(0, 20);
        }

        return cleaned;
    }

    private void validateBalance(List<TransactionParticular> particulars) {
        BigDecimal totalDebits = BigDecimal.ZERO;
        BigDecimal totalCredits = BigDecimal.ZERO;

        for (TransactionParticular particular : particulars) {
            if ("D".equals(particular.getTranType())) {
                totalDebits = totalDebits.add(particular.getAmount());
            } else if ("C".equals(particular.getTranType())) {
                totalCredits = totalCredits.add(particular.getAmount());
            }
        }

        if (totalDebits.compareTo(totalCredits) != 0) {
            log.warn("Transaction is not balanced. Debits: {}, Credits: {}", totalDebits, totalCredits);
            // Optionally throw an exception or adjust amounts
        }
    }
}