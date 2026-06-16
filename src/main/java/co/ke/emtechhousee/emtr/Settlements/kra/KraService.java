package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchAction;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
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
import java.util.*;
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
            String reconDate = dateToString(targetDate);

            var cbkAccountsList = transactionFilePreview.processReconciliationFile(SourceType.TAX_CODES,
                    glMaintenanceId, reconDate, null).stream().map(kraMapper::toCbkAccount).toList();

            Set<String> itaxTaxCodes = cbkAccountsList.stream()
                    .filter(cbk -> "ITAX".equals(cbk.getSystem()))
                    .map(CbkAccount::getTaxCode)
                    .collect(Collectors.toSet());

            Set<String> customsTaxCodes = cbkAccountsList.stream()
                    .filter(cbk -> !"ITAX".equals(cbk.getSystem()))
                    .map(CbkAccount::getTaxCode)
                    .filter(code -> !itaxTaxCodes.contains(code))
                    .collect(Collectors.toSet());

            Map<String, String> taxCodeToAccount = new HashMap<>();
            for (CbkAccount cbk : cbkAccountsList) {
                if ("ITAX".equals(cbk.getSystem())) {
                    taxCodeToAccount.put(cbk.getTaxCode(), cbk.getCbkAccountNumber());
                }
            }

            List<RevenueCollection> revenueCollectionlist = transactionFilePreview.processReconciliationFile(SourceType
                            .REVENUE_COLLECTION, glMaintenanceId, reconDate, null)
                    .stream()
                    .map(kraMapper::revenueCollection)
                    .peek(rc -> rc.setCbkAccount(taxCodeToAccount.get(rc.getTaxCode())))
                    .toList();

            var sweepingSummaryList = transactionFilePreview.processReconciliationFile(SourceType
                            .SWEEPING_SUMMARY, glMaintenanceId, reconDate, null)
                    .stream().map(kraMapper::toSweepingSUmmary).toList();

            var customsFilteredRecords = sweepingSummaryList.stream()
                    .filter(swp -> customsTaxCodes.contains(swp.getTaxCode()))
                    .toList();

            var prnBreakDown = transactionFilePreview.processReconciliationFile(SourceType.PRN_BREAKDOWN,
                    glMaintenanceId, reconDate, null).stream().map(kraMapper::toPrnBreakDown).collect(Collectors.toList());

            BigDecimal totalItax = revenueCollectionlist.stream()
                    .map(RevenueCollection::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal totalSweepingSummary = sweepingSummaryList.stream()
                    .map(SweepingSummary::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal totalCustoms = customsFilteredRecords.stream()
                    .map(SweepingSummary::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

            return new KraResponse(revenueCollectionlist, sweepingSummaryList, customsFilteredRecords, cbkAccountsList,
                    prnBreakDown, totalCustoms, totalItax, totalSweepingSummary);

        } catch (FilerException e) {
            throw new RuntimeException(e);
        }
    }

    public List<Kra> settlement(Long glMaintenanceId, Date reconDate) {
        Date targetDate = normalizeToMidnight(reconDate);
        var glMaintenance = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new RuntimeException("gl  not found"));

        KraResponse kraResponse = preprocessKraFiles(glMaintenanceId, targetDate);

        List<Kra> kraList = new ArrayList<>(kraResponse.revenueCollectionList().stream()
                .map(kraEntity -> kraMapper.fromRevenueCollectionToKra(kraEntity, normalizeToMidnight(reconDate))).toList());

        kraList.addAll(kraResponse.customsTransactionsSummaryList().stream()
                .map(kraEntity -> kraMapper.fromSweepingSummaryToKra(kraEntity, normalizeToMidnight(reconDate))).toList());
        var glBalance = glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceType(glMaintenanceId, targetDate, SourceType.SOURCE);

        var exceptionsSource = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.SOURCE);
        var exceptionsDestination = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.DESTINATION);
        var matchedSources = transactionsRepository.findByStatusIgnoreCaseAndGlAndLastCheckedDateAndSource("Match", glMaintenance, reconDate, SourceType.SOURCE);
        List<Transactions> manualMatches = new ArrayList<>();
//        List<Map<String, BigDecimal>> ibTransactions =new ArrayList<>(new HashMap<>());
        if (!exceptionsDestination.isEmpty()) {
            for (var exception : exceptionsDestination) {
                if (exception.getManualMatchAction().equals(ManualMatchAction.MATCH)) {
                    var prnBreakdownFilteredException = kraResponse.prnBreakDowns().stream().filter(
                            pb -> pb.prn().equals(exception.getRrn())).collect(Collectors.toList());
                    for (var prn : prnBreakdownFilteredException) {
                        log.warn("Kra balances before:::{}", kraResponse.toString());
                        Optional<Kra> kraToAdd = kraList.stream().filter(kra -> kra.getTaxCode().equals(prn.taxCode())).findFirst();
                        kraToAdd.ifPresentOrElse(
                                kra -> kra.setAmount(
                                        kra.getAmount().add(prn.amount())
                                ),
                                () -> {
                                    Kra newKra = new Kra();
                                    newKra.setTaxCode(prn.taxCode());
                                    newKra.setAmount(prn.amount());
                                    kraList.add(newKra);
                                }
                        );
                    }
                    }

if(!matchedSources.isEmpty()) {
    for (var matchedSource : matchedSources) {
        if(matchedSource.getTranDate().equals(matchedSource.getValueDate())){
          var prnBreakdownFilteredMatches= kraResponse.prnBreakDowns().stream().filter(
                  pb-> pb.prn().equals(matchedSource.getRrn())).collect(Collectors.toList());
          for (var prn : prnBreakdownFilteredMatches) {
              Optional<Kra> kraItemsToRemove = kraList.stream().filter(kra -> kra.getTaxCode().equals(prn.taxCode())).findFirst();
              kraItemsToRemove.ifPresent(kra -> {
                  kra.getAmount().subtract(prn.amount());
//                  kraItemsToRemove.ifPresent(kraList::remove);

          }
          );
        }
    }

}
                    manualMatches.add(exception);

                }

            }

        }

        kraBalanceRepository.save(
                kraMapper.toKraBalances(kraResponse.totalCustoms(),
                        kraResponse.totalItax(), BigDecimal.valueOf(glBalance.getClosingBalance()), targetDate));

        return kraRepository.saveAll(kraList);


    }


    public KraPostingFile generateKRApostingFile(Long glMaintenanceId, Date targetDate) {
        var reconDate = normalizeToMidnight(targetDate);
        var glMaintenance = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new RuntimeException("gl  not found"));
        var exceptionsSource = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.SOURCE);
        var exceptionsDestination = transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.DESTINATION);
        var kraPosting = kraRepository.findAllByPostingDate(reconDate);
        log.warn("exception source___>{}", exceptionsSource);
        log.warn("exception Destination___>{}", exceptionsDestination);
        List<Transactions> manualMatches = new ArrayList<>();
//        if (!exceptionsDestination.isEmpty()){
//            for (var exception : exceptionsDestination) {
//                if (exception.getManualMatchAction().equals(ManualMatchAction.MATCH)){
//                    manualMatches.add(exception);
//                }
//            }
//        }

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
