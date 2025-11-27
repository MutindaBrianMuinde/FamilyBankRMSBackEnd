package co.ke.emtechhousee.emtr.ReconEngine.HelperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.enums.ExceptionReason;
import co.ke.emtechhousee.emtr.ReconEngine.enums.Status;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Component
@Slf4j
@RequiredArgsConstructor
public class ReconHelperMethods {

    private final SimpleDateFormat TIME_STAMP_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    private final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");
    private final MockService mockService;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    @PersistenceContext
    private EntityManager entityManager;
    

    public static String buildLockKey(Long glId, String processingDate) {
        return glId + "_" + processingDate;
    }

    public Validator validator(Transactions transaction1, Transactions transaction2,
                               GlMaintenance gl1, GlMaintenance gl2, boolean strictMode) {
        if (!strictMode) return Validator.valid();
        List<String> errors = new ArrayList<>();

        if (!Objects.equals(gl1.getId(), gl2.getId())) {
            errors.add(String.format("Matched but completed in wrong GL. Core GL: %s (%s), ThirdParty mapped to GL: %s (%s)",
                    gl1.getGlName(), gl1.getGlNumber(), gl2.getGlName(), gl2.getGlNumber()));
        }

        String gl1Number = safeString(transaction1.getGlAccount()).toUpperCase().trim();
        String tpSmtmtAcc = safeString(transaction2.getStatementAccount()).toUpperCase().trim();

        if (!gl1Number.isEmpty() && !gl1Number.equals(safeString(gl1.getGlNumber()).trim().toUpperCase())) {
            errors.add("Core glAccount does not match expected GL number");
        }
        if (!tpSmtmtAcc.isEmpty() && !tpSmtmtAcc.equals(safeString(gl1.getStatementAccountNumber()).trim().toUpperCase())) {
            errors.add("Third-party statementAccount does not match expected");
        }
        boolean valid = errors.isEmpty();
        return new Validator(valid, valid ? null : String.join("; ", errors));
    }

    public String now() { return TIME_STAMP_FORMAT.format(new Date()); }

    public boolean isAmountColumn(String columnName) {
        if (columnName == null) return false;

        String lowerColumn = columnName.toLowerCase();
        return lowerColumn.contains("amount") ||
                lowerColumn.startsWith("columna") ||
                lowerColumn.startsWith("columnb") ||
                lowerColumn.startsWith("columnc") ||
                lowerColumn.startsWith("columnd") ||
                lowerColumn.startsWith("columne");
    }

    public Date parseProcessingDate(String dateStr) throws InvalidDateFormatException, ParseException {
        DATE_FORMAT.setLenient(false);
        Date date = DATE_FORMAT.parse(dateStr);
        if (!DATE_FORMAT.format(date).equals(dateStr)) throw new InvalidDateFormatException();
        return date;
    }

    public Date safeParseDate(Object value) {
        if (value == null) return null;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);

        switch (value) {
            case Date date -> {
                return date;
            }
            case String str -> {
                try {
                    return sdf.parse(str.trim());
                } catch (ParseException ignored) {
                    return null;
                }
            }
            case Long epoch -> {
                return new Date(epoch);
            }
            default -> {
            }
        }

        return null;
    }

    public String safeString(Object o) { return o == null ? "" : String.valueOf(o).trim(); }

    public BigDecimal safeBigDecimal(Object o) {
        switch (o) {
            case null -> {
                return BigDecimal.ZERO;
            }
            case BigDecimal bd -> {
                return bd;
            }
            case Number n -> {
                return new BigDecimal(n.toString());
            }
            case String s -> {
                try {
                    return new BigDecimal(s.replace(",", "").trim());
                } catch (Exception ignored) {
                }
            }
            default -> {
            }
        }
        return BigDecimal.ZERO;
    }

    public Object parseValue(String raw, Class<?> type) {

        try {
            if (type == String.class) return raw;

            if (type == BigDecimal.class) return new BigDecimal(raw);

            if (type == Long.class) return Long.valueOf(raw);

            if (type == Integer.class) return Integer.valueOf(raw);

            if (type == Boolean.class) {
                return raw.equalsIgnoreCase("true") ||
                        raw.equalsIgnoreCase("yes")  ||
                        raw.equalsIgnoreCase("1");
            }

            if (type == Date.class) {
                LocalDate ld = LocalDate.parse(raw);
                return java.sql.Date.valueOf(ld);
            }

            if (type == LocalDateTime.class) {
                return LocalDateTime.parse(raw.replace(" ", "T"));
            }

            return null;

        } catch (Exception ex) {
            return null;
        }
    }

    public void processCombinedFiles(List<GlMaintenance> validatedGls,
                                     ModuleType moduleType,
                                     Date processingDate,
                                     List<Transactions> allCoreRecords,
                                     List<Transactions> allThirdPartyRecords,
                                     Map<Transactions, GlMaintenance> transactionsGlMap){
        boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
        boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());

        Map<String, GlMaintenance> glNumberMap = new HashMap<>();
        Map<String, GlMaintenance> statementAccountMap = new HashMap<>();

        for (GlMaintenance gl : validatedGls) {
            if(gl.getGlNumber() != null) {
                glNumberMap.put(gl.getGlNumber().trim().toUpperCase(), gl);
            }
            if(gl.getStatementAccountNumber() != null) {
                statementAccountMap.put(gl.getStatementAccountNumber().trim().toUpperCase(), gl);
            }
        }
        if(isCoreCombined) {
            GlMaintenance firstGl = validatedGls.get(0);
            List<Transactions> combinedCoreRecords = Optional.ofNullable(mockService.getCoreTips(firstGl.getId(), processingDate))
                    .orElse(Collections.emptyList());
            mapTransactionsToGl(combinedCoreRecords, glNumberMap, statementAccountMap, allCoreRecords, transactionsGlMap, "CORE");
            log.info("Combined Core files: {} records mapped to {} GLs",
                    combinedCoreRecords.size(), validatedGls.size());
        }

        if (isThirdPartyCombined) {
            GlMaintenance firstGl = validatedGls.get(0);
            List<Transactions> combinedThirdPartyRecords = Optional.ofNullable(mockService.getThirdPartyTips(firstGl.getId(), processingDate))
                    .orElse(Collections.emptyList());
            mapTransactionsToGl(combinedThirdPartyRecords, glNumberMap, statementAccountMap, allThirdPartyRecords, transactionsGlMap, "THIRDPARTY");
            log.info("Combined thirdparty files: {} records mapped to {} GLs",
                    combinedThirdPartyRecords.size(), validatedGls.size());
        }
    }

    private void mapTransactionsToGl(List<Transactions> transactions,
                                     Map<String, GlMaintenance> glNumberMap,
                                     Map<String, GlMaintenance> statementAccountMap,
                                     List<Transactions> targetList,
                                     Map<Transactions, GlMaintenance> glMap,
                                     String source) {
        for (Transactions t : transactions) {
            GlMaintenance mappedGl = findMatchingGl(t, glNumberMap, statementAccountMap);
            if (mappedGl != null) {
                glMap.put(t, mappedGl);
                targetList.add(t);
            } else {
                log.warn("Could not map {} transaction RRN {} to any GL. GL Account: {}, Statement Account: {}",
                        source, t.getRrn(), t.getGlAccount(), t.getStatementAccount());
            }
        }
    }

    private GlMaintenance findMatchingGl(Transactions transactions, Map<String, GlMaintenance> glNumberMap, Map<String, GlMaintenance> statementAccountMap) {
        if (transactions.getGlAccount() != null) {
            String normalizedGlAccount = transactions.getGlAccount().trim().toUpperCase();
            GlMaintenance gl = glNumberMap.get(normalizedGlAccount);
            if (gl != null) {return gl;}
        }
        if (transactions.getStatementAccount() != null) {
            String normalizedGlAccount = transactions.getStatementAccount().trim().toUpperCase();
            GlMaintenance gl = statementAccountMap.get(normalizedGlAccount);
            if (gl != null) {return gl;}
        }
        return null;
    }

    public void markUnmatched(Transactions transaction, GlMaintenance gl, String source, Date processingDate, String errorDescription) {
        transaction.setStatus(Status.EXCEPTION);
        transaction.setExceptionReason(ExceptionReason.WRONG_ACCOUNT_COMPLETION);
        transaction.setDescription("Completed in wrong account: " + errorDescription);
        transaction.setGlMaintenance(gl);
        transaction.setSource(source);
        transaction.setReconDate(processingDate);
        transaction.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
    }

    @Getter
    public static class Validator {
        private final boolean isValid;
        private final String errorDescription;

        public Validator(boolean isValid, String errorDescription) {
            this.isValid = isValid;
            this.errorDescription = errorDescription;
        }

        public static Validator valid() {
            return new Validator(true, null);
        }
    }

}
