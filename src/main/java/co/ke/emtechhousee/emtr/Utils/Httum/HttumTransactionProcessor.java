package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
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
     * Process a transaction using the approved HTTUM configuration for its module
     */


    public TransactionHeader processTransaction(Transactions transaction) {

        // Get approved config for this transaction's module
        HttumConfig config = httumConfigService.getApprovedConfigForModule(
                transaction.getGlMaintenance().getModuleType().getId());

        if (config == null) {
            throw new IllegalStateException(
                    "No approved HTTUM configuration found for module: " +
                            transaction.getGlMaintenance().getModuleType().getModuleName());
        }

        TransactionHeader header = createTransactionHeader(transaction);
        List<TransactionParticular> particulars =
                createTransactionParticulars(transaction, config);

        header.setParticulars(particulars);
        return header;
    }


    private String getUserEmail() {
        try {
            return ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
        } catch (Exception e) {
            return "anonymous";
        }
    }
    private TransactionHeader createTransactionHeader(Transactions transaction) {
        String userEmail = getUserEmail();

        TransactionHeader header = new TransactionHeader();
        header.setRrn(transaction.getRrn());
        header.setReconType(transaction.getGlMaintenance().getModuleType().getModuleName());
        header.setStatus("PENDING");
        header.setReconDate(new Date());
        header.setAmount(transaction.getTranAmount());
        header.setEnteredBy(userEmail);
        header.setEnteredDate(new Date());
        header.setTranDate(transaction.getTranDate());
        header.setTranId(transaction.getTranId());
        header.setBankId(transaction.getSource().name());
        header.setAccount(getCustomerAccount(transaction, null)); // Will be set based on config

        return header;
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
            BigDecimal amount = calculateAmount(transaction, glEntry);
            particular.setAmount(amount);

            // Build narration
            String narration = buildNarration(transaction, glEntry.getNarrationConfig());
            particular.setNarration(narration);

            // Set other fields
            particular.setAccCurrency(transaction.getAccountCurrency());
            particular.setSolId(transaction.getSolId());
            particular.setValueDate(transaction.getValueDate() != null ?
                    transaction.getValueDate().toString() : null);
            particular.setHeaderFK(transaction.getRrn());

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

    private BigDecimal calculateAmount(Transactions transaction, GlEntryConfig glEntry) {
        BigDecimal mainAmount = transaction.getTranAmount() != null ?
                transaction.getTranAmount() : BigDecimal.ZERO;

        switch (glEntry.getAmountSource()) {
            case MAIN_AMOUNT:
                return mainAmount;

            case PERCENTAGE:
                if (glEntry.getPercentageValue() == null) {
                    throw new IllegalStateException("Percentage value not configured for entry order: " +
                            glEntry.getEntryOrder());
                }
                return mainAmount.multiply(glEntry.getPercentageValue())
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);

            case FIXED:
                if (glEntry.getFixedAmount() == null) {
                    throw new IllegalStateException("Fixed amount not configured for entry order: " +
                            glEntry.getEntryOrder());
                }
                return glEntry.getFixedAmount();

            case COLUMN:
                if (glEntry.getAmountColumn() == null) {
                    throw new IllegalStateException("Amount column not configured for entry order: " +
                            glEntry.getEntryOrder());
                }
                return getAmountFromColumn(transaction, glEntry.getAmountColumn());

            default:
                throw new IllegalStateException("Unknown amount source: " + glEntry.getAmountSource());
        }
    }

    private BigDecimal getAmountFromColumn(Transactions transaction, String columnName) {
        try {
            Field field = Transactions.class.getDeclaredField(columnName);
            field.setAccessible(true);
            Object value = field.get(transaction);

            if (value == null) {
                return BigDecimal.ZERO;
            }

            if (value instanceof BigDecimal) {
                return (BigDecimal) value;
            } else if (value instanceof Number) {
                return new BigDecimal(value.toString());
            } else {
                return new BigDecimal(value.toString());
            }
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


