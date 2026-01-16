package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Services.ChargeIdentifierService;
import co.ke.emtechhousee.emtr.ReconEngine.models.ManualExecutionRequest;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.processing.FilerException;
import java.io.FileNotFoundException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;

@Component
@Slf4j
@RequiredArgsConstructor
public class ReconHelperMethods {

    private final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");
    private final ReconStatusRepo reconStatusRepo;
    private final TransactionFilePreview transactionFilePreview;
    private final TransactionsRepository transactionsRepository;
    private final ChargeIdentifierRepository chargeIdentifierRepo;
    private final ChargeIdentifierService chargeIdentificationService;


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


    public void getRecords(List<GlMaintenance> validatedGls, String reconDateStr,  Date processingDate, List<Transactions> allCoreRecords, List<Transactions> allThirdPartyRecords, Map<Integer, GlMaintenance> coreGlMap, Map<Integer, GlMaintenance> thirdPartyGlMap, boolean isCoreCombined, boolean isThirdPartyCombined, Long moduleTypeId) throws Exception {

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
            List<Transactions> combinedCoreRecords = transactionsMapper(Optional.of(transactionFilePreview.processReconciliationFile(SourceType.SOURCE, validatedGls.getFirst().getId(), reconDateStr).getSecond()).orElse(Collections.emptyList()));
            int startIndex = allCoreRecords.size();
            mapTransactionsToGl(combinedCoreRecords, glNoStatementAccMap, allCoreRecords, coreGlMap, "CORE", startIndex);
            log.info("Combined Core files: {} new records (total with outstanding: {})", combinedCoreRecords.size(), allCoreRecords.size());
        } else {
            for (GlMaintenance gl : validatedGls) {

                List<Transactions> coreRecords = transactionsMapper(Optional.of(transactionFilePreview.processReconciliationFile(SourceType.SOURCE, gl.getId(), reconDateStr).getSecond()).orElse(Collections.emptyList()));

                List<ChargeIdentifier> chargeIdentifiers = chargeIdentifierRepo.findByGlMaintenance_IdAndSourceType(gl.getId(),SourceType.SOURCE);

                if (!chargeIdentifiers.isEmpty()) {
                    chargeIdentificationService.identifyCharges(coreRecords, chargeIdentifiers);
                }

                int coreFirstIndex = allCoreRecords.size();

                for (Transactions t : coreRecords) {
                    allCoreRecords.add(t);
                    coreGlMap.put(coreFirstIndex++, gl);
                }

                log.info("GL {}: {} core records", gl.getGlName(), coreRecords.size());
            }
        }

        if (isThirdPartyCombined) {
            List<Transactions> combinedThirdPartyRecords = transactionsMapper(Optional.of(transactionFilePreview.processReconciliationFile(SourceType.DESTINATION, validatedGls.getFirst().getId(), reconDateStr).getSecond()).orElse(Collections.emptyList()));
            int startIndex = allThirdPartyRecords.size();
            mapTransactionsToGl(combinedThirdPartyRecords, glNoStatementAccMap, allThirdPartyRecords, thirdPartyGlMap, "THIRDPARTY", startIndex);
            log.info("Combined ThirdParty files: {} new records (total with outstanding: {})", combinedThirdPartyRecords.size(), allThirdPartyRecords.size());

        } else {
            for (GlMaintenance gl : validatedGls) {
                List<Transactions> thirdPartyRecords = transactionsMapper(Optional.of(transactionFilePreview.processReconciliationFile(SourceType.DESTINATION, gl.getId(), reconDateStr).getSecond()).orElse(Collections.emptyList()));

                List<ChargeIdentifier> chargeIdentifiers = chargeIdentifierRepo.findByGlMaintenance_IdAndSourceType(gl.getId(),SourceType.DESTINATION);

                if (!chargeIdentifiers.isEmpty()) {
                    chargeIdentificationService.identifyCharges(thirdPartyRecords, chargeIdentifiers);
                }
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


    private List<Transactions> transactionsMapper(List<TransactionRecord> transactionRecords) {

        if (transactionRecords == null || transactionRecords.isEmpty()) {
            return Collections.emptyList();
        }
        return transactionRecords.stream()
                .filter(Objects::nonNull)
                .map(txn -> Transactions.builder()
                        .rrn(txn.getRrn())
                        .solId(txn.getSolId())
                        .customerAccount(txn.getCustomerAccount())
                        .tranId(txn.getTranId())
                        .branch(txn.getBranch())
                        .tranDate(stringToDate(txn.getTranDate()))
                        .valueDate(stringToDate(txn.getValueDate()))
                        .commissionAmount(txn.getCommissionAmount())
                        .fxAmount(txn.getFxAmount())
                        .agentCode(txn.getAgentCode())
                        .refNum(txn.getRefNum())
                        .tranRemarks(txn.getTranRemarks())
                        .tranParticular(txn.getTranParticular())
                        .tranParticular2(txn.getTranParticular2())
                        .tranType(txn.getTranType())
                        .tranAmount(txn.getTranAmount())
                        .totalAmount(txn.getTotalAmount())
                        .feeAmount(txn.getFeeAmount())
                        .refCurrency(txn.getRefCurrency())
                        .accountCurrency(txn.getAccountCurrency())
                        .rate(txn.getRate())
                        .channel(txn.getChannel())
                        .invoiceId(txn.getInvoiceId())
                        .consumerId(txn.getConsumerId())
                        .tranEventCode(txn.getTranEventCode())
                        .paymentTrackingId(txn.getPaymentTrackingId())
                        .tranStatus(txn.getTranStatus())
                        .statementAccount(txn.getStatementAccount())
                        .glAccount(txn.getGlAccount())
                        .phoneNumber(txn.getPhoneNumber())
                        .cardNumber(txn.getCardNumber())
                        .columnA(txn.getColumnA())
                        .columnB(txn.getColumnB())
                        .columnC(txn.getColumnC())
                        .columnD(txn.getColumnD())
                        .columnE(txn.getColumnE())
                        .columnF(txn.getColumnF())
                        .columnG(txn.getColumnG())
                        .columnH(txn.getColumnH())
                        .columnI(txn.getColumnI())
                        .columnJ(txn.getColumnJ())
                        .columnK(txn.getColumnK())
                        .columnL(txn.getColumnL())
                        .columnM(txn.getColumnM())
                        .columnN(txn.getColumnN())
                        .columnO(txn.getColumnO())
                        .columnP(txn.getColumnP())
                        .columnQ(txn.getColumnQ())
                        .columnR(txn.getColumnR())
                        .columnS(txn.getColumnS())
                        .columnT(txn.getColumnT())
                        .columnU(txn.getColumnU())
                        .columnV(txn.getColumnV())
                        .columnW(txn.getColumnW())
                        .columnX(txn.getColumnX())
                        .columnY(txn.getColumnY())
                        .columnZ(txn.getColumnZ())
                        .build())
                .toList();
    }



    private Date stringToDate(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(s);
        } catch (ParseException e) {
            return null;
        }
    }



}