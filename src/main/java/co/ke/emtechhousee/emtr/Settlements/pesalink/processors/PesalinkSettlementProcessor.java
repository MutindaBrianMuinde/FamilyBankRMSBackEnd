package co.ke.emtechhousee.emtr.Settlements.pesalink.processors;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenance;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenanceRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges.RmRanges;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewSummary;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Component
@RequiredArgsConstructor
public class PesalinkSettlementProcessor {

    private final TransactionFilePreview transactionFilePreview;
    private final RateMaintenanceRepository rateMaintenanceRepository;
    private final SettlementRepository settlementRepository;
    private final ModuleSessionRepository moduleSessionRepository;

    private static final DateTimeFormatter INPUT_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter OUTPUT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("MMM");

    @Transactional
    public void save(SettlementProcessRequest request, ModuleType moduleType) {

        String settlementDate = request.getSettlementDate();
        Long sessionId        = request.getSessionId();
        Date parsedDate       = parseSettlementDate(settlementDate);

        if (settlementRepository.existsByModuleType_IdAndSession_IdAndSettlementDate(
                moduleType.getId(), sessionId, parsedDate)) {
            throw new ResourceValidationException(
                    "Settlement records for this session and date have already been submitted.");
        }

        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, sessionId, settlementDate, rawRecords);

        if (rawRecords.isEmpty()) {
            throw new ResourceValidationException(
                    "No settlement records found to save for date: " + settlementDate);
        }

        ModuleSession session = resolveSession(sessionId);

        List<Settlements> entities = settlementsMapper(
                rawRecords, parsedDate, moduleType,
                moduleType.getGlMaintenances().getFirst(), session);

        settlementRepository.saveAll(entities);

        log.info("Saved {} Pesalink settlement records — module: {}, session: {}, date: {}",
                entities.size(), moduleType.getModuleName(), sessionId, settlementDate);
    }

    public List<ReviewRow> buildAllRows(Long moduleTypeId, Long sessionId,
                                        String settlementDate, Date parsedDate,
                                        ModuleType moduleType) {
        List<Settlements> allEntities = settlementRepository
                .findAllForSession(moduleTypeId, sessionId, parsedDate);

        if (allEntities.isEmpty()) {
            throw new ResourceValidationException(
                    "No saved records found. Please process settlement first.");
        }

        return buildReviewRowsInternal(allEntities, settlementDate, moduleType);
    }

    public ReviewSummary computeReviewSummary(List<ReviewRow> rows) {

        BigDecimal totalCredits = rows.stream()
                .filter(r -> "C".equalsIgnoreCase(r.getDrCr()))
                .map(ReviewRow::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalDebits = rows.stream()
                .filter(r -> "D".equalsIgnoreCase(r.getDrCr()))
                .map(ReviewRow::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long totalCreditCount = rows.stream()
                .filter(r -> "C".equalsIgnoreCase(r.getDrCr()))
                .count();

        long totalDebitCount = rows.stream()
                .filter(r -> "D".equalsIgnoreCase(r.getDrCr()))
                .count();

        return new ReviewSummary(
                totalCredits,
                totalDebits,
                totalCredits.subtract(totalDebits),
                totalCreditCount,
                totalDebitCount);
    }

    @SneakyThrows
    private void populateSettlementRecords(ModuleType moduleType, Long sessionId,
                                           String settlementDate,
                                           List<TransactionRecord> allRecords) {
        for (GlMaintenance gl : moduleType.getGlMaintenances()) {
            FileProcessingResult result = transactionFilePreview
                    .processReconciliationFileWithBalances(
                            SourceType.SETTLEMENT, gl.getId(),
                            settlementDate, sessionId, moduleType);

            if (result != null && result.getTransactions() != null) {
                allRecords.addAll(result.getTransactions());
                log.info("GL {} contributed {} records", gl.getId(), result.getTransactions().size());
            }
        }
    }

    private List<Settlements> settlementsMapper(List<TransactionRecord> rawRecords,
                                                Date settlementDate,
                                                ModuleType moduleType,
                                                GlMaintenance glMaintenance,
                                                ModuleSession session) {
        if (rawRecords == null || rawRecords.isEmpty()) {
            return Collections.emptyList();
        }

        String currency = moduleType.getGlMaintenances().getFirst().getCurrency().getCurrencyName();

        return rawRecords.stream()
                .filter(Objects::nonNull)
                .map(txn -> Settlements.builder()
                        .transactionType(txn.getTranType())
                        .gl_account(txn.getGlAccount())
                        .cardNumber(txn.getCardNumber())
                        .settlementDate(settlementDate)
                        .referenceNumber(txn.getRrn())
                        .settlementAmount(txn.getTranAmount())
                        .subsidiary(moduleType.getSubsidiary().getSubsidiaryName())
                        .currency(currency)
                        .valueDate(
                                Optional.ofNullable(txn.getColumnR())
                                        .map(ldt -> Date.from(
                                                ldt.atZone(ZoneId.of("Africa/Nairobi")).toInstant()))
                                        .orElse(null))
                        .partTranType(txn.getTranType())
                        .transParticular(txn.getTranParticular())
                        .terminalNumber(txn.getChannel())
                        .glMaintenance(glMaintenance)
                        .moduleType(moduleType)
                        .session(session)
                        .build())
                .toList();
    }

    private List<ReviewRow> buildReviewRowsInternal(List<Settlements> entities, String settlementDate, ModuleType moduleType) {
        String finCycle   = deriveFinCycle(settlementDate);
        String periodCode = derivePeriodCode(settlementDate);
        String initDate   = formatInitiationDate(settlementDate);
        String currency   = moduleType.getGlMaintenances().getFirst().getCurrency().getCurrencyName();

        AtomicInteger currNo = new AtomicInteger(1);
        List<ReviewRow> rows = new ArrayList<>();

        for (Settlements s : entities) {

            BigDecimal amount = Optional.ofNullable(s.getSettlementAmount())
                    .map(a -> a.setScale(2, RoundingMode.HALF_UP))
                    .orElse(BigDecimal.ZERO);

            rows.add(buildRow(s, amount, currNo.getAndIncrement(),
                    finCycle, periodCode, initDate, currency,
                    s.getTransParticular()));

            if ("D".equalsIgnoreCase(s.getTransactionType())) {
                BigDecimal chargeAmount = calculateChargeAmount(amount, moduleType);
                rows.add(buildRow(s, chargeAmount, currNo.getAndIncrement(),
                        finCycle, periodCode, initDate, currency,
                        "Charges " + s.getTransParticular()));
            }
        }

        return rows;
    }

    private ReviewRow buildRow(Settlements s, BigDecimal amount, int currNo,
                               String finCycle, String periodCode, String initDate,
                               String currency, String addlText) {
        return ReviewRow.builder()
                .transactionType(s.getTransactionType())
                .glAccount(s.getGl_account())
                .cardNumber(s.getCardNumber())
                .settlementDate(s.getSettlementDate())
                .referenceNumber(s.getReferenceNumber())
                .settlementAmount(s.getSettlementAmount())
                .subsidiary(s.getSubsidiary())
                .currency(s.getCurrency())
                .valueDate(s.getValueDate())
                .partTranType(s.getPartTranType())
                .transParticular(s.getTransParticular())
                .terminalNumber(s.getTerminalNumber())
                .glMaintenanceId(s.getGlMaintenance().getId())
                .moduleTypeId(s.getModuleType().getId())
                .sessionId(s.getSession().getId())
                .sourceCode("")
                .batchNo("")
                .branchCode("0")
                .currNo(currNo)
                .uploadStat("O")
                .finCycle(finCycle)
                .periodCode(periodCode)
                .ccyCd(currency)
                .initiationDate(initDate)
                .amount(amount)
                .lcyEquivalent(amount)
                .exchRate(BigDecimal.ONE)
                .account(s.getGl_account())
                .accountBranch("000")
                .txnCode("ATA")
                .drCr(s.getTransactionType())
                .addlText(addlText)
                .instrumentNo(s.getReferenceNumber())
                .build();
    }

    public Page<ReviewRow> getSettlementRows(Long moduleTypeId, Long sessionId, String settlementDate, ModuleType moduleType, Pageable pageable) {
        Date parsedDate = parseSettlementDate(settlementDate);

        List<ReviewRow> allRows = buildAllRows(moduleTypeId, sessionId,
                settlementDate, parsedDate, moduleType);

        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), allRows.size());

        if (start > allRows.size()) {
            return new PageImpl<>(Collections.emptyList(), pageable, allRows.size());
        }

        return new PageImpl<>(allRows.subList(start, end), pageable, allRows.size());
    }

    public BigDecimal calculateChargeAmount(BigDecimal transactionAmount, ModuleType moduleType) {

        RateMaintenance rate = rateMaintenanceRepository
                .findActiveFixedRateForModule(moduleType.getId(), moduleType.getSubsidiary().getId())
                .orElseThrow(() -> new ResourceValidationException(
                        "No active FIXED_VALUE rate maintenance found for module type ["
                                + moduleType.getModuleName() + "] and subsidiary ["
                                + moduleType.getSubsidiary().getSubsidiaryName() + "]. "
                                + "Please configure and verify a rate before processing."));

        RmRanges matchedRange = rate.getRmRanges().stream()
                .filter(r -> transactionAmount.compareTo(r.getLowerLimit()) >= 0
                        && transactionAmount.compareTo(r.getUpperLimit()) <= 0)
                .findFirst()
                .orElseThrow(() -> new ResourceValidationException(
                        "Transaction amount [" + transactionAmount + "] does not fall "
                                + "within any configured range for rate [" + rate.getRateCode() + "]. "
                                + "Please review the rate maintenance ranges."));

        if (matchedRange.getFixedShare() == null) {
            throw new ResourceValidationException(
                    "Fixed share is not set for the matched range in rate ["
                            + rate.getRateCode() + "] covering ["
                            + matchedRange.getLowerLimit() + " - " + matchedRange.getUpperLimit() + "].");
        }

        return matchedRange.getFixedShare().setScale(2, RoundingMode.HALF_UP);
    }

    private ModuleSession resolveSession(Long sessionId) {
        return moduleSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceValidationException("Session not found: " + sessionId));
    }

    public Date parseSettlementDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (Exception e) {
            throw new RuntimeException("Invalid settlement date: " + dateStr, e);
        }
    }

    private String formatInitiationDate(String dateStr) {
        return LocalDate.parse(dateStr, INPUT_FMT).format(OUTPUT_FMT);
    }

    public Page<ReviewRow> preview(SettlementProcessRequest request,
                                   ModuleType moduleType,
                                   Pageable pageable) {
        List<ReviewRow> allRows = buildAllRowsFromFile(request, moduleType);

        int start = (int) pageable.getOffset();
        int end   = Math.min(start + pageable.getPageSize(), allRows.size());

        if (start > allRows.size()) {
            return new PageImpl<>(Collections.emptyList(), pageable, allRows.size());
        }

        return new PageImpl<>(allRows.subList(start, end), pageable, allRows.size());
    }


    private List<ReviewRow> buildReviewRowsFromRaw(List<TransactionRecord> rawRecords,
                                                   String settlementDate,
                                                   Date parsedDate,
                                                   ModuleType moduleType,
                                                   ModuleSession session,
                                                   String currency) {
        String finCycle   = deriveFinCycle(settlementDate);
        String periodCode = derivePeriodCode(settlementDate);
        String initDate   = formatInitiationDate(settlementDate);

        AtomicInteger currNo = new AtomicInteger(1);
        List<ReviewRow> rows = new ArrayList<>();

        GlMaintenance gl = moduleType.getGlMaintenances().getFirst();

        for (TransactionRecord txn : rawRecords) {
            if (txn == null) continue;

            BigDecimal amount = Optional.ofNullable(txn.getTranAmount())
                    .map(a -> a.setScale(2, RoundingMode.HALF_UP))
                    .orElse(BigDecimal.ZERO);

            // Build a transient Settlements object just for row building — not saved
            Settlements transient_ = Settlements.builder()
                    .transactionType(txn.getTranType())
                    .gl_account(txn.getGlAccount())
                    .cardNumber(txn.getCardNumber())
                    .settlementDate(parsedDate)
                    .referenceNumber(txn.getRrn())
                    .settlementAmount(txn.getTranAmount())
                    .subsidiary(moduleType.getSubsidiary().getSubsidiaryName())
                    .currency(currency)
                    .valueDate(
                            Optional.ofNullable(txn.getColumnR())
                                    .map(ldt -> Date.from(
                                            ldt.atZone(ZoneId.of("Africa/Nairobi")).toInstant()))
                                    .orElse(null))
                    .partTranType(txn.getTranType())
                    .transParticular(txn.getTranParticular())
                    .terminalNumber(txn.getChannel())
                    .glMaintenance(gl)
                    .moduleType(moduleType)
                    .session(session)
                    .build();

            rows.add(buildRow(transient_, amount, currNo.getAndIncrement(),
                    finCycle, periodCode, initDate, currency, txn.getTranParticular()));

            if ("D".equalsIgnoreCase(txn.getTranType())) {
                BigDecimal chargeAmount = calculateChargeAmount(amount, moduleType);
                rows.add(buildRow(transient_, chargeAmount, currNo.getAndIncrement(),
                        finCycle, periodCode, initDate, currency,
                        "Charges " + txn.getTranParticular()));
            }
        }

        return rows;
    }

    public List<ReviewRow> buildAllRowsFromFile(SettlementProcessRequest request, ModuleType moduleType) {
        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, request.getSessionId(),
                request.getSettlementDate(), rawRecords);

        if (rawRecords.isEmpty()) {
            throw new ResourceValidationException(
                    "No settlement records found in file for date: " + request.getSettlementDate());
        }

        Date parsedDate = parseSettlementDate(request.getSettlementDate());
        ModuleSession session = resolveSession(request.getSessionId());
        String currency = moduleType.getGlMaintenances().getFirst().getCurrency().getCurrencyName();

        return buildReviewRowsFromRaw(rawRecords, request.getSettlementDate(),
                parsedDate, moduleType, session, currency);
    }

    private String deriveFinCycle(String dateStr) {
        return "FY" + LocalDate.parse(dateStr, INPUT_FMT).getYear();
    }

    private String derivePeriodCode(String dateStr) {
        return LocalDate.parse(dateStr, INPUT_FMT).format(PERIOD_FMT);
    }
}