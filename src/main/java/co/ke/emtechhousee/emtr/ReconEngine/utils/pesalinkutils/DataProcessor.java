package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.utils.RadixSort;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.PesalinkPostReconResult;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;


@Component
@RequiredArgsConstructor
@Slf4j
public class DataProcessor {
    private final RadixSort sorter;
    private final GLBalanceRepository glBalanceRepository;
    private final GlBalanceService glBalanceService;

    public List<Transactions> processPesalinkTransactions(List<Transactions> coreRecords, ModuleType moduleType, ModuleSession session, Date processingDate) {

        if (coreRecords == null || coreRecords.size() < 2) {
            return coreRecords == null ? Collections.emptyList() : coreRecords;
        }
        sorter.sort(coreRecords);
        log.info("Pesalink: sorted {} core records by serialNumber", coreRecords.size());

        assignSequenceNumbers(coreRecords);
        BigDecimal previousClosingBalance = fetchPreviousClosingBalance(moduleType, session);
        int anchorIndex = findAnchorIndex(coreRecords, previousClosingBalance, session);

        List<Transactions> slice = new ArrayList<>(coreRecords.subList(anchorIndex + 1, coreRecords.size()));

        log.info("Pesalink: anchor at sequenceNumber={} (index={}). Sending {} records to recon, ignoring {}.", coreRecords.get(anchorIndex).getSequenceNumber(), anchorIndex, slice.size(), anchorIndex + 1);

        return slice;
    }


    private void assignSequenceNumbers(List<Transactions> sorted) {
        for (int i = 0; i < sorted.size(); i++) {
            sorted.get(i).setSequenceNumber(i + 1);
        }
    }

    private BigDecimal fetchPreviousClosingBalance(ModuleType moduleType, ModuleSession session) {
        String sessionName = session != null ? session.getSessionName() : "N/A";

        GLBalance previous = glBalanceRepository.findPreviousClosingBalance(moduleType, session, SourceType.SOURCE)
                .orElseThrow(() -> new RuntimeException("Previous session closing balance not available. " +
                                "No GL balance record found for module [" + moduleType.getModuleName() + "] " +
                                "session [" + sessionName + "] sourceType [SOURCE]. " +
                                "Ensure the previous session reconciliation was completed and its " +
                                "closing balance was saved before running this session."));

        if (previous.getClosingBalance() == null) {
            throw new RuntimeException(
                    "Previous session closing balance is null for module [" +
                            moduleType.getModuleName() + "] session [" + sessionName + "]. " +
                            "The GL balance record exists (id=" + previous.getId() + ") but " +
                            "closingBalance field is not populated.");
        }

        BigDecimal closing = BigDecimal.valueOf(previous.getClosingBalance());
        log.info("Pesalink: fetched previous closing balance={} from GLBalance id={} session={}",
                closing, previous.getId(), sessionName);
        return closing;
    }


    private int findAnchorIndex(List<Transactions> coreRecords, BigDecimal previousClosingBalance, ModuleSession session) {

        String sessionName = session != null ? session.getSessionName() : "N/A";

        for (int i = 0; i < coreRecords.size(); i++) {
            Transactions txn = coreRecords.get(i);
            BigDecimal runningBal = txn.getRunningBalance();

            if (runningBal != null && runningBal.compareTo(previousClosingBalance) == 0) {
                log.info("Pesalink: anchor found — sequenceNumber={}, runningBalance={}, " +
                                "rrn={}, tranId={}",
                        txn.getSequenceNumber(), runningBal,
                        txn.getRrn(), txn.getTranId());
                return i;
            }
        }

        BigDecimal minSeen = coreRecords.stream()
                .map(Transactions::getRunningBalance)
                .filter(Objects::nonNull)
                .min(BigDecimal::compareTo)
                .orElse(null);
        BigDecimal maxSeen = coreRecords.stream()
                .map(Transactions::getRunningBalance)
                .filter(Objects::nonNull)
                .max(BigDecimal::compareTo)
                .orElse(null);

        throw new RuntimeException("Previous closing balance [" + previousClosingBalance + "] not found in any " + "record's runningBalance field for session [" + sessionName + "]. " + "Total records scanned: " + coreRecords.size() + ". " +
                "Running balance range in file: [" + minSeen + " → " + maxSeen + "]. " +
                "Verify the uploaded file is correct, complete, and matches the expected session.");
    }


    public PesalinkPostReconResult handlePesalinkTail(List<Transactions> reconciledSlice, ModuleType moduleType, ModuleSession session, Date processingDate, GlMaintenance glMaintenance) {

        if (reconciledSlice == null || reconciledSlice.isEmpty()) {
            return new PesalinkPostReconResult(Collections.emptyList(), null, false, 0);
        }

        int tailStartIndex = detectConsecutivePendingTailStart(reconciledSlice);

        if (tailStartIndex == -1) {
            log.info("Pesalink: no consecutive PENDING tail detected. All {} records will be persisted.",
                    reconciledSlice.size());
            return new PesalinkPostReconResult(reconciledSlice, null, false, reconciledSlice.getLast().getSequenceNumber());
        }

        List<Transactions> kept = new ArrayList<>(reconciledSlice.subList(0, tailStartIndex));
        List<Transactions> dropped = reconciledSlice.subList(tailStartIndex, reconciledSlice.size());

        Transactions cutoffRecord = reconciledSlice.get(tailStartIndex - 1);
        BigDecimal newClosingBalance = cutoffRecord.getRunningBalance();

        log.info("Pesalink: consecutive PENDING tail detected. " +
                        "Tail starts at index={} (sequenceNumber={}). " +
                        "Dropping {} records. Cutoff record sequenceNumber={}, runningBalance={}.",
                tailStartIndex,
                dropped.getFirst().getSequenceNumber(),
                dropped.size(),
                cutoffRecord.getSequenceNumber(),
                newClosingBalance);

        if (newClosingBalance != null) {
            saveSessionClosingBalance(newClosingBalance, moduleType, session, processingDate, glMaintenance);
        } else {
            log.warn("Pesalink: cutoff record (sequenceNumber={}) has null runningBalance. " +
                            "Cannot update closing balance for session [{}].",
                    cutoffRecord.getSequenceNumber(),
                    session != null ? session.getSessionName() : "N/A");
        }

        return new PesalinkPostReconResult(kept, newClosingBalance, true, cutoffRecord.getSequenceNumber());
    }


    private int detectConsecutivePendingTailStart(List<Transactions> slice) {
        int n = slice.size();

        int tailEnd = n - 1;
        int tailStart = tailEnd;


        if (!isPending(slice.get(tailEnd))) {
            return -1;
        }

        while (tailStart > 0 && isPending(slice.get(tailStart - 1))) {
            tailStart--;
        }

        if (tailStart == 0) {
            log.warn("Pesalink: all {} records in the slice are PENDING. " +
                    "Cannot determine closing balance — no non-PENDING anchor exists before tail. " +
                    "Persisting all records as-is.", n);
            return -1;
        }

        for (int i = tailEnd; i > tailStart; i--) {
            int current  = slice.get(i).getSequenceNumber();
            int previous = slice.get(i - 1).getSequenceNumber();
            if (current - previous != 1) {

                log.info("Pesalink: trailing PENDING records exist but are NOT strictly consecutive " +
                                "(gap between sequenceNumber={} and {}). Persisting all records.",
                        previous, current);
                return -1;
            }
        }

        return tailStart;
    }

    private boolean isPending(Transactions txn) {
        return CONSTANTS.PENDING.equalsIgnoreCase(txn.getStatus())
                || (txn.getStatus() == null);
    }


    private void saveSessionClosingBalance(BigDecimal newClosingBalance, ModuleType moduleType, ModuleSession session, Date processingDate, GlMaintenance glMaintenance) {


        Double currentOpening = glBalanceRepository.findPreviousClosingBalance(moduleType, session, SourceType.SOURCE).map(GLBalance::getClosingBalance).orElse(null);

        GLBalance updated = GLBalance.builder()
                .glAccount(glMaintenance.getGlNumber())
                .glMaintenance(glMaintenance)
                .moduleType(moduleType)
                .session(session)
                .reconDate(processingDate)
                .sourceType(SourceType.SOURCE)
                .openingBalance(currentOpening)
                .closingBalance(newClosingBalance.doubleValue())
                .build();

        glBalanceService.saveGlBalances(List.of(updated));

        log.info("Pesalink: saved new closing balance={} for module={}, session={}, date={}",
                newClosingBalance,
                moduleType.getModuleName(),
                session != null ? session.getSessionName() : "N/A",
                processingDate);
    }

}
