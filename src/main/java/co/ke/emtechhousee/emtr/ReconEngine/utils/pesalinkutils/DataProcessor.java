package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.utils.RadixSort;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.models.SerialTracker;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.repositories.SerialTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.CompletableFuture;


@Component
@RequiredArgsConstructor
@Slf4j
public class DataProcessor {
    private final RadixSort sorter;
    private final SerialTrackerRepository serialTrackerRepository;
    private final GlBalanceService glBalanceService;

    public List<Transactions> processPesalinkTransactions(List<Transactions> coreRecords, ModuleType moduleType, ModuleSession session, Date processingDate, List<GlMaintenance> gls) {

        if (coreRecords == null || coreRecords.size() < 2) {
            return coreRecords == null ? Collections.emptyList() : coreRecords;
        }
        sorter.sort(coreRecords);
        assignSequenceNumbers(coreRecords);
        log.info("Pesalink: sorted {} core records by serialNumber", coreRecords.size());

        Optional<SerialTracker> serial = resolvePreviousSerial(moduleType, session, processingDate);

        if (serial.isEmpty()) {
            throw new ResourceNotFoundException("System cannot find the serial for this session, make sure it was saved");
        }

        SerialTracker tracker = serial.get();
        String boundaryTranId = tracker.getBoundaryTranId();

        int anchorIndex = findAnchorByTranId(coreRecords, boundaryTranId);

        if (anchorIndex == coreRecords.size() - 1) {
            throw new RuntimeException("Verify the correct file was uploaded for this session and date");
        }
        List<Transactions> slice = new ArrayList<>(coreRecords.subList(anchorIndex, coreRecords.size()));

        if (tracker.getClosingRunningBalance() != null && !gls.isEmpty()) {
            final GlMaintenance gl = gls.getFirst();
            final BigDecimal openingBal = tracker.getClosingRunningBalance();

            CompletableFuture.runAsync(() -> {
                try {
                    GLBalance openingBalance = GLBalance.builder()
                            .glAccount(gl.getGlNumber())
                            .glMaintenance(gl)
                            .moduleType(moduleType)
                            .session(session)
                            .reconDate(processingDate)
                            .sourceType(SourceType.SOURCE)
                            .openingBalance(openingBal.doubleValue())
                            .build();
                    glBalanceService.saveGlBalances(List.of(openingBalance));
                } catch (Exception e) {
                    log.error("Error while saving OPNBAL", e);
                }
            });
        }
        return slice;
    }


    private void assignSequenceNumbers(List<Transactions> sorted) {
        for (int i = 0; i < sorted.size(); i++) {
            sorted.get(i).setSequenceNumber(i + 1);
        }
    }

    private Optional<SerialTracker> resolvePreviousSerial(ModuleType moduleType, ModuleSession session, Date reconDate){
        int currentSessionOrder = session.getSessionOrder();

        if (currentSessionOrder > 1) {
            Optional<SerialTracker> sameDatePrevious = serialTrackerRepository.findByModuleTypeAndSessionOrderAndReconDate(moduleType, currentSessionOrder -1, reconDate);
            if (sameDatePrevious.isEmpty()) {
                throw new ResourceNotFoundException("System cannot find the serial for this session, make sure it was saved");
            }
            return sameDatePrevious;
        } else {
            return serialTrackerRepository.findPreviousDateLastBoundary(moduleType, reconDate);
        }
    }

    private int findAnchorByTranId(List<Transactions> records, String border) {
        for (int i = 0; i < records.size(); i++) {
            if (border.equals(records.get(i).getTranId())) {
                return i;
            }
        }
         throw new ResourceNotFoundException("AC_ENTRY_SR_NO not found in the current records, The files may be incorrect, incomplete or belong to a different date");
    }

}
