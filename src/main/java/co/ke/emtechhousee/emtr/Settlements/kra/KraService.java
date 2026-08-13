package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchAction;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Settlements.kra.enums.KraType;
import co.ke.emtechhousee.emtr.Settlements.kra.records.*;
import co.ke.emtechhousee.emtr.Settlements.kra.mapper.KraMapper;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.processing.FilerException;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@Service
//@RequiredArgsConstructor
@Slf4j
public class KraService {

    private final TransactionFilePreview transactionFilePreview;
    private final KraMapper kraMapper;
    private final KraRepository kraRepository;
    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;

    private final GlBalanceService glBalanceService;

    public KraService(TransactionFilePreview transactionFilePreview, KraMapper kraMapper, KraRepository kraRepository, TransactionsRepository transactionsRepository,
                      GlMaintenanceRepository glMaintenanceRepository, GlBalanceService glBalanceServic) {
        this.transactionFilePreview = transactionFilePreview;
        this.kraMapper = kraMapper;
        this.kraRepository = kraRepository;
        this.transactionsRepository = transactionsRepository;
        this.glMaintenanceRepository = glMaintenanceRepository;
        this.glBalanceService = glBalanceServic;

    }


    public KraResponse preprocessKraFiles(Long glMaintenanceId, Date targetDate,Date startDate) {
        try {
            String reconDate = dateToString(targetDate);

            var cbkAccountsList = transactionFilePreview.processReconciliationFile(SourceType.TAX_CODES,
                    glMaintenanceId, reconDate, null).stream().map(kraMapper::toCbkAccount).toList();

            Set<String> itaxTaxCodes = cbkAccountsList.stream()
                    .filter(cbk -> "ITAX".equals(cbk.getSystem()))
                    .map(CbkAccount::getTaxCode)
                    .collect(Collectors.toSet());

            Set<String> customsTaxCodes = cbkAccountsList.stream()
                    .filter(cbk -> "ICMS".equals(cbk.getSystem()) || "EGMS".equals(cbk.getSystem()))
                    .map(CbkAccount::getTaxCode)
                    .filter(code -> !itaxTaxCodes.contains(code))
                    .collect(Collectors.toSet());

            log.warn("set of customs {}", customsTaxCodes);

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

            List<RevenueCollection> customReport=new ArrayList<>();
            customReport = transactionFilePreview.processReconciliationFile(SourceType
                            .CUSTOM_REPORT, glMaintenanceId, reconDate, null)
                    .stream()
                    .map(kraMapper::revenueCollection)
                    .peek(rc -> rc.setCbkAccount(taxCodeToAccount.get(rc.getTaxCode())))
                    .toList();


//            var sweepingSummaryList = transactionFilePreview.processReconciliationFile(SourceType
//                            .SWEEPING_SUMMARY, glMaintenanceId, reconDate, null)
//                    .stream().map(kraMapper::toSweepingSUmmary).toList();
//
//            var customsFilteredRecords = sweepingSummaryList.stream()
//                    .filter(swp -> customsTaxCodes.contains(swp.getTaxCode()))
//                    .toList();

            var prnBreakDown = transactionFilePreview.processReconciliationFile(SourceType.PRN_BREAKDOWN,
                    glMaintenanceId, reconDate, null).stream().map(kraMapper::toPrnBreakDown).collect(Collectors.toList());

            BigDecimal totalItax = revenueCollectionlist.stream()
                    .map(RevenueCollection::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            log.warn("total Itax {}", totalItax);

//            BigDecimal totalSweepingSummary = sweepingSummaryList.stream()
//                    .map(SweepingSummary::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
//            log.warn("total sweeping summary {}", totalSweepingSummary);
//            for (SweepingSummary s : sweepingSummaryList) {
//                log.warn("sweeping summary ::: taxCode={} | amount={}", s.getTaxCode(), s.getAmount());
//            }
            BigDecimal totalCustoms = customReport.stream()
                    .map(RevenueCollection::getAmount)
                    .map(amount -> amount == null ? BigDecimal.ZERO : amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return new KraResponse(revenueCollectionlist, customReport,
//                    sweepingSummaryList, customsFilteredRecords,
                    cbkAccountsList,
                    prnBreakDown,
                    totalCustoms, totalItax, BigDecimal.ZERO);

        } catch (FilerException e) {
            throw new RuntimeException(e);
        }
    }
public KraResponse preprocessKraFilesBatch(Long glMaintenanceId, Date targetDate, Date startDate) {
    try {
        List<Date> dateRange = buildDateRange(startDate, targetDate);

        List<CbkAccount> cbkAccountsList = new ArrayList<>();
        List<RevenueCollection> revenueCollectionlist = new ArrayList<>();
        List<RevenueCollection> customReport = new ArrayList<>();
        List<PrnBreakDown> prnBreakDown = new ArrayList<>();

        for (Date date : dateRange) {
            String reconDate = dateToString(date);

            cbkAccountsList.addAll(
                    transactionFilePreview.processReconciliationFile(SourceType.TAX_CODES,
                                    glMaintenanceId, reconDate, null)
                            .stream().map(kraMapper::toCbkAccount).toList()
            );

            revenueCollectionlist.addAll(
                    transactionFilePreview.processReconciliationFile(SourceType.REVENUE_COLLECTION,
                                    glMaintenanceId, reconDate, null)
                            .stream().map(kraMapper::revenueCollection).toList()
            );

            customReport.addAll(
                    transactionFilePreview.processReconciliationFile(SourceType.CUSTOM_REPORT,
                                    glMaintenanceId, reconDate, null)
                            .stream().map(kraMapper::revenueCollection).toList()
            );

            prnBreakDown.addAll(
                    transactionFilePreview.processReconciliationFile(SourceType.PRN_BREAKDOWN,
                                    glMaintenanceId, reconDate, null)
                            .stream().map(kraMapper::toPrnBreakDown).toList()
            );
        }

        // Combine multi-day records by taxCode: first record's non-amount fields win,
        // amount is summed across all matching taxCode entries.
        revenueCollectionlist = combineByTaxCode(revenueCollectionlist);
        customReport = combineByTaxCode(customReport);

        Set<String> itaxTaxCodes = cbkAccountsList.stream()
                .filter(cbk -> "ITAX".equals(cbk.getSystem()))
                .map(CbkAccount::getTaxCode)
                .collect(Collectors.toSet());

        Set<String> customsTaxCodes = cbkAccountsList.stream()
                .filter(cbk -> "ICMS".equals(cbk.getSystem()) || "EGMS".equals(cbk.getSystem()))
                .map(CbkAccount::getTaxCode)
                .filter(code -> !itaxTaxCodes.contains(code))
                .collect(Collectors.toSet());

        log.warn("set of customs {}", customsTaxCodes);

        Map<String, String> taxCodeToAccount = new HashMap<>();
        for (CbkAccount cbk : cbkAccountsList) {
            if ("ITAX".equals(cbk.getSystem())) {
                taxCodeToAccount.put(cbk.getTaxCode(), cbk.getCbkAccountNumber());
            }
        }

        revenueCollectionlist.forEach(rc -> rc.setCbkAccount(taxCodeToAccount.get(rc.getTaxCode())));
        customReport.forEach(rc -> rc.setCbkAccount(taxCodeToAccount.get(rc.getTaxCode())));

        BigDecimal totalItax = revenueCollectionlist.stream()
                .map(RevenueCollection::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.warn("total Itax {}", totalItax);

        BigDecimal totalCustoms = customReport.stream()
                .map(RevenueCollection::getAmount)
                .map(amount -> amount == null ? BigDecimal.ZERO : amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new KraResponse(revenueCollectionlist, customReport,
                cbkAccountsList,
                prnBreakDown,
                totalCustoms, totalItax, BigDecimal.ZERO);

    } catch (FilerException e) {
        throw new RuntimeException(e);
    }
}

    private List<RevenueCollection> combineByTaxCode(List<RevenueCollection> records) {
        Map<String, RevenueCollection> combined = new LinkedHashMap<>();

        for (RevenueCollection rc : records) {
            combined.merge(rc.getTaxCode(), rc, (existing, incoming) -> {
                BigDecimal existingAmount = existing.getAmount() == null ? BigDecimal.ZERO : existing.getAmount();
                BigDecimal incomingAmount = incoming.getAmount() == null ? BigDecimal.ZERO : incoming.getAmount();
                existing.setAmount(existingAmount.add(incomingAmount));
                return existing;
            });
        }

        return new ArrayList<>(combined.values());
    }

    private List<Date> buildDateRange(Date startDate, Date targetDate) {
        if (startDate == null) {
            return List.of(targetDate);
        }
        List<Date> dates = new ArrayList<>();
        LocalDate start = startDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate end = targetDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            dates.add(Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant()));
        }
        return dates;
    }


    @Transactional
    public List<Kra> settlement(Long glMaintenanceId, Date reconDate,Date startDate) {
        Date targetDate = normalizeToMidnight(reconDate);
        var glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new RuntimeException("gl not found"));
        deleteKra(reconDate, glMaintenanceId);
        KraResponse kraResponse = preprocessKraFiles(glMaintenanceId, targetDate,startDate);


//    glBalanceService
//            .findByGlMaintenanceIdAndReconDateAndSourceTypeOptionl(
//                    glMaintenanceId,
//                    reconDate,
//                    SourceType.REVENUE_COLLECTION)
//            .ifPresent(glBalance -> {
//                throw new ResourceValidationException("Settlement for the date has already been done.");
//            });

        List<Kra> kraList = buildInitialKraList(kraResponse, targetDate, glMaintenanceId);

//        var glBalance = glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceType(
//                glMaintenanceId, targetDate, SourceType.SOURCE);



//        var exceptionsDestination = transactionsRepository
//                .findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.DESTINATION);

        var exceptionsSource = transactionsRepository
                .findByStatusIgnoreCaseAndGlAndReconDateBetweenAndSource("Exception", glMaintenance,startDate, reconDate, SourceType.SOURCE);

        var matchedSources = transactionsRepository
                .findByStatusIgnoreCaseAndGlAndReconDateBetweenAndSource("Match", glMaintenance, startDate,reconDate, SourceType.SOURCE);
        log.warn("Custom balance BEFORE.............{}  Itax balance  .........{}", kraResponse.totalCustoms(), kraResponse.totalItax());

//        applyManualMatchesAdditions(kraList, kraResponse, exceptionsDestination, reconDate, glMaintenanceId);
        applyCoreExceptionsdditions(kraList,kraResponse,exceptionsSource,reconDate,glMaintenanceId);
        applyMatchedSourceDeductions(kraList, kraResponse, matchedSources,startDate);

        log.warn("Custom balance AFTER.............{}  Itax balance  .........{}", kraResponse.totalCustoms(), kraResponse.totalItax());
        kraRepository.saveAll(kraList);

        BigDecimal recomputedItax = kraList.stream()
                .filter(kra -> kra.getKraType() == KraType.INCOME)
                .map(Kra::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal recomputedCustoms = kraList.stream()
                .filter(kra -> kra.getKraType() == KraType.CUSTOMS)
                .map(kra -> kra.getAmount() == null ? BigDecimal.ZERO : kra.getAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
//        glBalanceService.saveGlBalances(List.of(
//                kraMapper.toGlBalance(recomputedCustoms==null?0:recomputedCustoms.doubleValue(), SourceType.SWEEPING_SUMMARY, glMaintenance, reconDate),
//                kraMapper.toGlBalance(recomputedItax==null?0:recomputedItax.doubleValue(), SourceType.REVENUE_COLLECTION, glMaintenance, reconDate)));

        List<GLBalance> balancesToSave = new ArrayList<>(List.of(
                kraMapper.toGlBalance(recomputedCustoms == null ? 0 : recomputedCustoms.doubleValue(), SourceType.SWEEPING_SUMMARY, glMaintenance, reconDate),
                kraMapper.toGlBalance(recomputedItax == null ? 0 : recomputedItax.doubleValue(), SourceType.REVENUE_COLLECTION, glMaintenance, reconDate)
        ));
        if (startDate != null) {
          Optional< GLBalance> sourcebalance= glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceTypeOptionl(
                    glMaintenanceId, reconDate, SourceType.SOURCE);
           if(sourcebalance==null||sourcebalance.isEmpty()||!sourcebalance.get().getSettled()){

            BigDecimal totalSourceBalance = sumSourceBalance(glMaintenanceId, startDate, reconDate);
            log.warn("Total SOURCE balance from {} to {} = {}", startDate, reconDate, totalSourceBalance);
            var sourcebalanced=   kraMapper.toGlBalance(totalSourceBalance.doubleValue(), SourceType.SOURCE, glMaintenance, reconDate);
            sourcebalanced.setSettled(Boolean.TRUE);
            balancesToSave.add(sourcebalanced);
        }}

        glBalanceService.saveGlBalances(balancesToSave);


        return kraList;
    }


    public Page<Kra> getAllKraRecords(Long glMaintenanceId, Date reconDate, KraType kraType,Pageable pageable) {
        return kraRepository.findAllByPostingDateAndGlId(reconDate, glMaintenanceId, pageable);
    }

    //    @Transactional
    public void deleteKra(Date reconDate, Long glId) {
        log.warn("deleting kra table");
        kraRepository.deleteByPostingDateAndGlId(reconDate, glId);
    }

//    private List<Kra> buildInitialKraList(KraResponse kraResponse, Date targetDate, Long glId) {
//        List<Kra> kraList = new ArrayList<>(kraResponse.iTaxReports().stream()
//                .map(rc -> kraMapper.fromRevenueCollectionToKra(rc, targetDate, glId,KraType.INCOME))
//                .toList());
//        List<Kra> customList = new ArrayList<>(kraResponse.customReports().stream()
//                .map(rc -> kraMapper.fromRevenueCollectionToKra(rc, targetDate, glId,KraType.CUSTOMS))
//                .toList());
//
//        kraList.addAll(customList);
//
////        kraList.addAll(kraResponse.customsTransactionsSummaryList().stream()
////                .map(swp -> kraMapper.fromSweepingSummaryToKra(swp, targetDate, glId))
////                .toList());
////
////        log.info("[KRA BUILD] Initial list size: {} | ITAX records: {} | Customs records: {}",
////                kraList.size(),
////                kraResponse.iTaxReports().size(),
////                kraResponse.customsTransactionsSummaryList().size());
//
//        kraList.forEach(kra ->
//                log.info("[KRA BUILD] taxCode={} | amount={}", kra.getTaxCode(), kra.getAmount()));
//
//        return kraList;
//    }

private List<Kra> buildInitialKraList(KraResponse kraResponse, Date targetDate, Long glId) {
    List<Kra> kraList = new ArrayList<>(kraResponse.iTaxReports().stream()
            .map(rc -> kraMapper.fromRevenueCollectionToKra(rc, targetDate, glId, KraType.INCOME))
            .toList());

    List<Kra> customList = new ArrayList<>(kraResponse.customReports().stream()
            .map(rc -> kraMapper.fromRevenueCollectionToKra(rc, targetDate, glId, KraType.CUSTOMS))
            .toList());

    kraList.addAll(customList);

    List<Kra> validKraList = kraList.stream()
            .filter(kra -> {
                boolean valid = kra.getAmount() != null;
                if (!valid) {
                    log.error("[KRA BUILD] Dropping record with null amount | taxCode={} | glId={} | type={}",
                            kra.getTaxCode(), glId, kra.getKraType());
                }
                return valid;
            })
            .toList();

//    validKraList.forEach(kra ->
//            log.info("[KRA BUILD] taxCode={} | amount={}", kra.getTaxCode(), kra.getAmount()));

    return validKraList;
}


    private void applyManualMatchesAdditions(List<Kra> kraList, KraResponse kraResponse,
                                             List<Transactions> exceptionsDestination, Date reconDate, Long glId) {

        if (exceptionsDestination.isEmpty()) return;

        Map<String, CbkAccount> cbkByTaxCode = kraResponse.cbkAccounts().stream()
                .collect(Collectors.toMap(CbkAccount::getTaxCode, cbk -> cbk, (a, b) -> a));

        for (var exception : exceptionsDestination) {
            if (exception.getManualMatchAction() != ManualMatchAction.MATCH) continue;
//            log.warn("exceptions is {}", exception);

            var matchingPrns = kraResponse.prnBreakDowns().stream()
                    .filter(pb -> pb.prn() != null)
                    .filter(pb -> exception.getRrn().equals(pb.prn()))
                    .collect(Collectors.toList());

//            log.warn("matchiing prns ... {}", matchingPrns);

            for (var prn : matchingPrns) {
                Optional<Kra> existing = kraList.stream()
                        .filter(kra -> kra.getKraType() == KraType.CUSTOMS)
                        .filter(kra -> kra.getTaxCode().equals(prn.taxCode()))
                        .findFirst();

                existing.ifPresentOrElse(
                        kra -> {

                            String currentDescription = kra.getDescription();
                            String amount = prn.amount().toPlainString();

                            BigDecimal before = kra.getAmount();
                            kra.setAmount(kra.getAmount().add(prn.amount()));
                            if (currentDescription == null || currentDescription.isBlank()) {
                                kra.setDescription("Manual Match Amounts added: " + amount);
                            } else {
                                kra.setDescription(currentDescription + ", " + amount);
                            }


//                            log.info("[KRA MANUAL MATCH] taxCode={} | prn={} | rrn={} | before={} | added={} | after={}",
//                                    prn.taxCode(), prn.prn(), exception.getRrn(),
//                                    before, prn.amount(), kra.getAmount());
                        },
                        () -> {
                            CbkAccount cbk = cbkByTaxCode.get(prn.taxCode());
                            if (cbk != null && !"ITAX".equals(cbk.getSystem())) {
                            Kra newKra = new Kra();


                            newKra.setTaxCode(prn.taxCode());
                            newKra.setAmount(prn.amount());

                                boolean isItax = "ITAX".equals(cbk.getSystem());

                                newKra.setKraType(isItax ? KraType.INCOME : KraType.CUSTOMS);
                                newKra.setCbkAccount(cbk.getCbkAccountNumber());
                                newKra.setTaxObligation(cbk.getObligationName());
                                newKra.setPostingDate(normalizeToMidnight(reconDate));
                                newKra.setDescription("New TaxCode. Manual Match Amounts added: " + prn.amount().toPlainString());
                                newKra.setGlId(glId);
//                            } else {
//                                log.warn("[KRA MANUAL MATCH] No CbkAccount found for taxCode={} — type/account/obligation left unset",
//                                        prn.taxCode());
//                            }

                            kraList.add(newKra);
//                            log.info("[KRA MANUAL MATCH] NEW record | taxCode={} | prn={} | rrn={} | amount={} | type={} | cbkAccount={} | obligation={}",
//                                    prn.taxCode(), prn.prn(), exception.getRrn(), prn.amount(),
//                                    newKra.getKraType(), newKra.getCbkAccount(), newKra.getTaxObligation());
                        }}
                );
            }
        }
    }

    private void applyCoreExceptionsdditions(List<Kra> kraList, KraResponse kraResponse,
                                             List<Transactions> exceptionCore, Date reconDate, Long glId) {

        if (exceptionCore.isEmpty()) return;

        Map<String, CbkAccount> cbkByTaxCode = kraResponse.cbkAccounts().stream()
                .collect(Collectors.toMap(CbkAccount::getTaxCode, cbk -> cbk, (a, b) -> a));

        for (var exception : exceptionCore) {
            if (exception.getManualMatchAction() == ManualMatchAction.MATCH) continue;
            if (exception.getRrn() == null) {
                throw new IllegalStateException(
                        "Transaction RRN is null while applying KRA core exception additions"
                );
            }

            var matchingPrns = kraResponse.prnBreakDowns().stream()
                    .map(pb -> {
                        if (pb == null) {
                            throw new IllegalStateException(
                                    "KRA response contains a null PRN breakdown while processing RRN Please Include the File: "
                                            + exception.getRrn()
                            );
                        }
                        return pb;
                    })
                    .filter(pb -> pb.prn() != null)
                    .filter(pb -> exception.getRrn().equals(pb.prn()))
                    .collect(Collectors.toList());
//            log.warn("matchiing prns ... {}", matchingPrns);

            for (var prn : matchingPrns) {
                Optional<Kra> existing = kraList.stream()
                        .filter(kra -> kra.getKraType() == KraType.CUSTOMS)
                        .filter(kra -> kra.getTaxCode().equals(prn.taxCode()))
                        .findFirst();

                existing.ifPresentOrElse(
                        kra -> {

                            String currentDescription = kra.getDescription();
                            String amount = prn.amount().toPlainString();

                            BigDecimal before = kra.getAmount();
                            kra.setAmount(kra.getAmount().add(prn.amount()));
                            if (currentDescription == null || currentDescription.isBlank()) {
                                kra.setDescription("Manual Match Amounts added: " + amount);
                            } else {
                                kra.setDescription(currentDescription + ", " + amount);
                            }


//                            log.info("[KRA MANUAL MATCH] taxCode={} | prn={} | rrn={} | before={} | added={} | after={}",
//                                    prn.taxCode(), prn.prn(), exception.getRrn(),
//                                    before, prn.amount(), kra.getAmount());
                        },
                        () -> {
                            CbkAccount cbk = cbkByTaxCode.get(prn.taxCode());
                            if (cbk != null && !"ITAX".equals(cbk.getSystem())) {
                                Kra newKra = new Kra();


                                newKra.setTaxCode(prn.taxCode());
                                newKra.setAmount(prn.amount());

                                boolean isItax = "ITAX".equals(cbk.getSystem());

                                newKra.setKraType(isItax ? KraType.INCOME : KraType.CUSTOMS);
                                newKra.setCbkAccount(cbk.getCbkAccountNumber());
                                newKra.setTaxObligation(cbk.getObligationName());
                                newKra.setPostingDate(normalizeToMidnight(reconDate));
                                newKra.setDescription("New TaxCode. Manual Match Amounts added: " + prn.amount().toPlainString());
                                newKra.setGlId(glId);
//                            } else {
//                                log.warn("[KRA MANUAL MATCH] No CbkAccount found for taxCode={} — type/account/obligation left unset",
//                                        prn.taxCode());
//                            }

                                kraList.add(newKra);
//                                log.info("[KRA MANUAL MATCH] NEW record | taxCode={} | prn={} | rrn={} | amount={} | type={} | cbkAccount={} | obligation={}",
//                                        prn.taxCode(), prn.prn(), exception.getRrn(), prn.amount(),
//                                        newKra.getKraType(), newKra.getCbkAccount(), newKra.getTaxObligation());
                            }}
                );
            }
        }
    }

    private void applyMatchedSourceDeductions(List<Kra> kraList, KraResponse kraResponse,
                                              List<Transactions> matchedSources,Date startDate) {
        if (matchedSources.isEmpty()) return;

        for (var matchedSource : matchedSources) {

            if (matchedSource.getMatchDate().equals(matchedSource.getReconDate())) continue;
            if(startDate!=null){
                Date matchDate = matchedSource.getMatchDate();

                if (!matchDate.before(matchedSource.getReconDate()) &&
                        !matchDate.after(startDate)) {
                    continue;
                }

            }

//            log.warn("Processing transaction prn... {} | reconDate: {} | matchDate: {}",
//                    matchedSource.getRrn(), matchedSource.getReconDate(), matchedSource.getMatchDate());

            var matchingPrns = kraResponse.prnBreakDowns().stream()
                    .filter(pb -> pb.prn() != null)
                    .filter(pb -> pb.prn().equals(matchedSource.getRrn()))
                    .toList();

//            log.warn(
//                    "RRN {} matched {} PRN records",
//                    matchedSource.getRrn(),
//                    matchingPrns.size()
//            );

            for (var prn : matchingPrns) {

                kraList.stream()
                        .filter(kra ->
                                kra.getTaxCode().equals(prn.taxCode()))
                        .forEach(kra -> {

                            BigDecimal current = kra.getAmount();
                            BigDecimal deduction = prn.amount();

                            if (deduction == null ||
                                    deduction.compareTo(BigDecimal.ZERO) <= 0) {
//                                log.warn("deduction is {}", deduction);
                                return;
                            }

                            if (current.compareTo(deduction) < 0) {
//                                log.warn(
//                                        "Would go negative: taxCode={}",
//                                        prn.taxCode()
//                                );
                                return;
                            }

                            BigDecimal before = current;

                            kra.setAmount(current.subtract(deduction));
                            kra.setDescription("Matched Transaction from KRA Deducted, Amount "+prn.amount());

//                            log.info(
//                                    "[KRA MATCH DEDUCT] taxCode={} before={} deducted={} after={}",
//                                    prn.taxCode(),
//                                    before,
//                                    deduction,
//                                    kra.getAmount()
//                            );
                        });
            }


        }
    }


    public KraPostingFile generateKRApostingFile(Long glMaintenanceId, Date targetDate, KraType kraType) {
        var reconDate = normalizeToMidnight(targetDate);
        var glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new RuntimeException("gl not found"));

        var exceptionsSource = transactionsRepository
                .findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.SOURCE);
        var exceptionsDestination = transactionsRepository
                .findByStatusIgnoreCaseAndGlAndDateAndSource("Exception", glMaintenance, reconDate, SourceType.DESTINATION);
        List<Kra> kraPosting = null;
        if (kraType == null) {
            kraPosting = kraRepository.findAllByPostingDate(reconDate);

        } else {
            kraPosting = kraRepository.findAllByPostingDateAndKraType(reconDate, kraType);
        }

//
//        log.warn("exception source___>{}", exceptionsSource);
//        log.warn("exception Destination___>{}", exceptionsDestination);


        var totalFblBalance = glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceType(glMaintenanceId, reconDate, SourceType.SOURCE).getClosingBalance();
        var totalCustoms = glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceType(glMaintenanceId, reconDate, SourceType.SWEEPING_SUMMARY).getClosingBalance();
        var totalItax = glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceType(glMaintenanceId, reconDate, SourceType.REVENUE_COLLECTION).getClosingBalance();
        var kraBalances = kraMapper.toKraBalances(BigDecimal.valueOf(totalCustoms), BigDecimal.valueOf(totalItax), BigDecimal.valueOf(totalFblBalance), reconDate);
        return KraPostingFile.builder()
                .kraPosting(kraPosting)
                .kraBalances(kraBalances)
                .build();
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
        return Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private BigDecimal sumSourceBalance(Long glMaintenanceId, Date startDate, Date targetDate) {
        List<Date> dateRange = buildDateRange(startDate, targetDate);
        return dateRange.stream()
                .map(date -> glBalanceService.findByGlMaintenanceIdAndReconDateAndSourceTypeOptionl(
                        glMaintenanceId, date, SourceType.SOURCE))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .map(gb -> BigDecimal.valueOf(gb.getClosingBalance()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}