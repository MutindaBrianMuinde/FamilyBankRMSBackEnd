package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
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
    private final ReconStatusRepo reconStatusRepo;
    private final TransactionFilePreview transactionFilePreview;
    private final TransactionsRepository transactionsRepository;


    public static long buildLockKey(Long moduleTypeId, Date processingDate) {
        return Objects.hash(moduleTypeId, processingDate.getTime());
    }

    public Validator validator(Transactions transaction1, Transactions transaction2,
                               GlMaintenance gl1, GlMaintenance gl2) {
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


    public void getRecords(List<GlMaintenance> validatedGls, String reconDateStr,  Date processingDate, List<Transactions> allCoreRecords, List<Transactions> allThirdPartyRecords, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, boolean isCoreCombined, boolean isThirdPartyCombined, Long moduleTypeId) {

        List<Transactions> outStandingCoreItems = getOutstandingTransactions(moduleTypeId, processingDate, SourceType.SOURCE);
        List<Transactions> outstandingThirdPartyItems = getOutstandingTransactions(moduleTypeId, processingDate, SourceType.DESTINATION);

        log.info("Found {} out standing core items and {} outstanding thirdparty items", outStandingCoreItems.size(), outstandingThirdPartyItems.size());

        int currentIndex = 0;
        for (Transactions item : outStandingCoreItems) {
            allCoreRecords.add(item);
            coreGlMap.put(currentIndex++, item.getGlMaintenance());
        }

        currentIndex = 0;
        for (Transactions item : outstandingThirdPartyItems) {
            allThirdPartyRecords.add(item);
            thirdPartyGlMap.put(currentIndex++, item.getGlMaintenance());
        }
        Map<String, GlMaintenance> glNoStatementAccMap = new HashMap<>();
        if (isCoreCombined || isThirdPartyCombined) {
            for (GlMaintenance gl : validatedGls) {
                glNoStatementAccMap.put(gl.getGlNumber().trim().toUpperCase(), gl);
                glNoStatementAccMap.put(gl.getStatementAccountNumber().trim().toUpperCase(), gl);
            }
        }

        if (isCoreCombined) {
//            List<Transactions> combinedCoreRecords = Optional.ofNullable(transactionFilePreview.processReconciliationFile(resolveFileSide(SourceType.SOURCE), reconDateStr, validatedGls.get(0).getId()))
            List<Transactions> combinedCoreRecords = Optional.ofNullable(mockService.getCoreTips(validatedGls.get(0).getId(), processingDate))
                    .orElse(Collections.emptyList());
            int startIndex = allCoreRecords.size();
            mapTransactionsToGl(combinedCoreRecords, glNoStatementAccMap, allCoreRecords, coreGlMap, "CORE", startIndex);
            log.info("Combined Core files: {} new records (total with outstanding: {})", combinedCoreRecords.size(), allCoreRecords.size());
        } else {
            for (GlMaintenance gl : validatedGls) {
//                List<Transactions> coreRecords = Optional.ofNullable(transactionFilePreview.processReconciliationFile(resolveFileSide(SourceType.SOURCE), reconDateStr, gl.getId()))
                List<Transactions> coreRecords = Optional.ofNullable(mockService.getCoreTips(gl.getId(), processingDate))
                        .orElse(Collections.emptyList());
                int coreFirstIndex = allCoreRecords.size();
                for (Transactions t : coreRecords) {
                    allCoreRecords.add(t);
                    coreGlMap.put(coreFirstIndex++, gl);
                }
                log.info("GL {}: {} core records", gl.getGlName(), coreRecords.size());
            }
        }

        if (isThirdPartyCombined) {
//            List<Transactions> combinedThirdPartyRecords = Optional.ofNullable(transactionFilePreview.processReconciliationFile(resolveFileSide(SourceType.DESTINATION), reconDateStr, validatedGls.get(0).getId()))
            List<Transactions> combinedThirdPartyRecords = Optional.ofNullable(mockService.getThirdPartyTips(validatedGls.get(0).getId(), processingDate))
                    .orElse(Collections.emptyList());
            int startIndex = allThirdPartyRecords.size();
            mapTransactionsToGl(combinedThirdPartyRecords, glNoStatementAccMap, allThirdPartyRecords, thirdPartyGlMap, "THIRDPARTY", startIndex);
            log.info("Combined ThirdParty files: {} new records (total with outstanding: {})", combinedThirdPartyRecords.size(), allThirdPartyRecords.size());

        } else {
            for (GlMaintenance gl : validatedGls) {
//                List<Transactions> thirdPartyRecords = Optional.ofNullable(transactionFilePreview.processReconciliationFile(resolveFileSide(SourceType.DESTINATION), reconDateStr, gl.getId()))
                List<Transactions> thirdPartyRecords = Optional.ofNullable(mockService.getThirdPartyTips(gl.getId(), processingDate))
                        .orElse(Collections.emptyList());
                int thirdPartyFirstIndex = allThirdPartyRecords.size();
                for (Transactions t : thirdPartyRecords) {
                    allThirdPartyRecords.add(t);
                    thirdPartyGlMap.put(thirdPartyFirstIndex++, gl);
                }
                log.info("GL {}: {} thirdParty records", gl.getGlName(), thirdPartyRecords.size());
            }
        }
    }


    private void mapTransactionsToGl(List<Transactions> transactions,
                                     Map<String, GlMaintenance> glNoStatementAccMap,
                                     List<Transactions> targetList,
                                     Map<Integer, GlMaintenance> glMap,
                                     String source,
                                     int startIndex) {
        for (Transactions t : transactions) {
            GlMaintenance mappedGl = findMatchingGl(t, glNoStatementAccMap);
            if (mappedGl != null) {
                targetList.add(t);
                glMap.put(startIndex++, mappedGl);
            } else {
                log.warn("Could not map {} transaction RRN {} to any GL. GL Account: {}, Statement Account: {}",
                        source, t.getRrn(), t.getGlAccount(), t.getStatementAccount());
            }
        }
    }

    private GlMaintenance findMatchingGl(Transactions transactions, Map<String, GlMaintenance> glNoStatementAccMap) {
        if (transactions.getGlAccount() != null) {
            String normalizedGlAccount = transactions.getGlAccount().trim().toUpperCase();
            GlMaintenance gl = glNoStatementAccMap.get(normalizedGlAccount);
            if (gl != null) {
                return gl;
            }
        }
        if (transactions.getStatementAccount() != null) {
            String normalizedStatementAccount = transactions.getStatementAccount().trim().toUpperCase();
            GlMaintenance gl = glNoStatementAccMap.get(normalizedStatementAccount);
            if (gl != null) {return gl;}
        }
        return null;
    }

    public record Validator(boolean isValid, String errorDescription) {}

    private List<Transactions> getOutstandingTransactions(Long moduleTypeId, Date processingDate, SourceType sourceType) {
        List<String> outstandingStatuses = reconStatusRepo.findReconStatusesToBeCarriedForward(moduleTypeId);
        if(outstandingStatuses.isEmpty()) {
            return Collections.emptyList();
        }
        return transactionsRepository.findOutstandingItemsByModuleAndStatuses(moduleTypeId, sourceType, outstandingStatuses, processingDate);
    }

    public ManualExecutionRequest.ManualMatchStatus validateAndConvertStatus(String status) {
        ManualExecutionRequest.ManualMatchStatus statusEnum =
                ManualExecutionRequest.ManualMatchStatus.valueOf(status.toUpperCase());
        if (!isValidStatus(statusEnum)) {
            throw new IllegalArgumentException(
                    "Invalid status: " + status +
                            ". Must be one of: PENDING_APPROVAL, APPROVED, REJECTED, EXECUTED");

        }
        return statusEnum;
    }

    public ManualExecutionRequest.ActionType validateAndConvertAction(String action) {
        if (action == null || action.isBlank()) return null;
        return ManualExecutionRequest.ActionType.valueOf(action.toUpperCase());
    }

    private boolean isValidStatus(ManualExecutionRequest.ManualMatchStatus status) {
        return status == ManualExecutionRequest.ManualMatchStatus.PENDING_APPROVAL ||
                status == ManualExecutionRequest.ManualMatchStatus.APPROVED ||
                status == ManualExecutionRequest.ManualMatchStatus.REJECTED ||
                status == ManualExecutionRequest.ManualMatchStatus.EXECUTED;
    }

    private String resolveFileSide(SourceType sourceType) {
        return switch (sourceType) {
            case SOURCE -> "CORE";
            case DESTINATION -> "THIRDPARTY";
        };
    }



}