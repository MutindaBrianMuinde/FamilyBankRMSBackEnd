package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconciliationEngine;
import co.ke.emtechhousee.emtr.Settlements.kra.records.*;
import co.ke.emtechhousee.emtr.Settlements.kra.mapper.KraMapper;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services.GlMaintenanceService;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.processing.FilerException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class KraService {

    private final TransactionFilePreview transactionFilePreview;
    private final KraMapper kraMapper;
    private final KraRepository kraRepository;
    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final KraBalanceRepository kraBalanceRepository;
    private final GlBalanceService glBalanceService;

    public KraResponse preprocessKraFiles(Long glMaintenanceId, Date targetDate) {
        try {

            String reconDate=dateToString(targetDate);
            var revenueCollectionlist = transactionFilePreview.processReconciliationFile(SourceType
                    .REVENUE_COLLECTION, glMaintenanceId,reconDate, null).stream().map(kraMapper::revenueCollection).toList();
            var sweepingSummaryList = transactionFilePreview.processReconciliationFile(SourceType
                    .SWEEPING_SUMMARY, glMaintenanceId, reconDate.toString(), null).stream().map(kraMapper::toSweepingSUmmary).toList();
            var cbkAccountsList = transactionFilePreview.processReconciliationFile(SourceType.TAX_CODES,
                    glMaintenanceId, reconDate.toString(), null).stream().map(kraMapper::toCbkAccount).toList();

            Set<String> customsTaxCodes = cbkAccountsList.stream()
                    .filter(cbk -> !"ITAX".equals(cbk.getSystem()))
                    .map(CbkAccount::getTaxCode)
                    .collect(Collectors.toSet());

            BigDecimal totalItax = revenueCollectionlist.stream().map(RevenueCollection::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal totalSweepingSummary = sweepingSummaryList.stream().map(SweepingSummary::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
//            BigDecimal totalCustoms=sweepingSummaryList.stream().filter(swp->swp.getTaxCode().equals(customsTaxCodes)).map(SweepingSummary::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);


            var customsFilteredRecords = sweepingSummaryList.stream()
                    .filter(swp -> customsTaxCodes.contains(swp.getTaxCode())).toList();

            BigDecimal totalCustoms = customsFilteredRecords.stream()
                    .map(SweepingSummary::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);


            return new KraResponse(revenueCollectionlist, sweepingSummaryList, customsFilteredRecords, cbkAccountsList, totalCustoms, totalItax, totalSweepingSummary);

        } catch (FilerException e) {
            throw new RuntimeException(e);
        }
    }

    public List<Kra> settlement(Long glMaintenanceId, Date reconDate) {
        Date targetDate=normalizeToMidnight(reconDate);

        KraResponse kraResponse = preprocessKraFiles(glMaintenanceId, targetDate);

        List<Kra> kraList = new ArrayList<>(kraResponse.revenueCollectionList().stream()
                .map(kraMapper::fromRevenueCollectionToKra).toList());

        kraList.addAll(kraResponse.sweepingSummaryList().stream()
                .map(kraMapper::fromSweepingSummaryToKra).toList());
        var glBalance = glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceType(glMaintenanceId, targetDate, SourceType.SOURCE);

        kraBalanceRepository.save(
                kraMapper.toKraBalances(kraResponse.totalCustoms(),
                        kraResponse.totalItax(), BigDecimal.valueOf(glBalance.getClosingBalance()), targetDate));

        return kraRepository.saveAll(kraList);


    }


    public KraPostingFile generateKRApostingFile(Long glMaintenanceId, Date reconDate) {

        var glMaintenance = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new RuntimeException("gl  not found"));
        var exceptionsSource = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.SOURCE);
        var exceptionsDestination = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.DESTINATION);
        var kraPosting=kraRepository.findAllByTranDate(reconDate);
        log.warn("exception source___>{}", exceptionsSource);
        log.warn("exception Destination___>{}", exceptionsDestination);

        var kraBalances = kraBalanceRepository.findByTranDate(reconDate).orElseThrow(() -> new ResourceNotFoundException("Kra balances not found"));
//        var postingFile = kraRepository.findAllByTranDate(reconDate);
        return KraPostingFile.builder()
//                .exceptionSource(exceptionsSource)
//                .exceptionDestination(exceptionsDestination)
                .kraPosting(kraPosting)
                .kraBalances(kraBalances).build();

    }

    private String dateToString(Date date) {
        if (date == null) return null;

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        return sdf.format(date);
    }
    private Date normalizeToMidnight(Date date) {
        LocalDate localDate = date.toInstant()
                .atZone(ZoneId.systemDefault())
                .toLocalDate();

        return Date.from(
                localDate.atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
        );
    }

}
