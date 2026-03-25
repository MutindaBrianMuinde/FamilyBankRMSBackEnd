package co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.processors;

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewResponse;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewSummary;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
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

    private static final DateTimeFormatter INPUT_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter OUTPUT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("MMM");


    @Transactional
    public void readData(SettlementProcessRequest request, ModuleType moduleType) {

        String settlementDate = request.getSettlementDate();
        ModuleSession session  = request.getModuleSession();
        Long sessionId         = session.getId();

        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, sessionId, settlementDate, rawRecords);

        if (rawRecords.isEmpty()) {
            log.warn("No Pesalink settlement records found — date: {}", settlementDate);
            return;
        }

        GlMaintenance primaryGl = moduleType.getGlMaintenances().getFirst();
        Date parsedDate         = parseSettlementDate(settlementDate);

        List<Settlements> entities = settlementsMapper(rawRecords, parsedDate, moduleType, primaryGl, session);


        // settlementRepository.saveAll(entities);

    }


    public ReviewResponse review(SettlementProcessRequest request, ModuleType moduleType, Pageable pageable) {

        String settlementDate = request.getSettlementDate();
        ModuleSession session  = request.getModuleSession();
        Long sessionId         = session.getId();

        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, sessionId, settlementDate, rawRecords);

        GlMaintenance primaryGl = moduleType.getGlMaintenances().getFirst();
        Date parsedDate         = parseSettlementDate(settlementDate);

        List<Settlements> entities = settlementsMapper(rawRecords, parsedDate, moduleType, primaryGl, session);

        List<ReviewRow> allRows = buildReviewRows(entities, settlementDate, moduleType);

        ReviewSummary summary = computeReviewSummary(allRows);

        int start = (int) pageable.getOffset();
        int end   = Math.min(start + pageable.getPageSize(), allRows.size());

        List<ReviewRow> pageContent =
                (start >= allRows.size()) ? Collections.emptyList()
                        : allRows.subList(start, end);

        Page<ReviewRow> page = new PageImpl<>(pageContent, pageable, allRows.size());

        return ReviewResponse.builder()
                .page(page)
                .totalCredits(summary.totalCredits())
                .totalDebits(summary.totalDebits())
                .netSettlement(summary.netSettlement())
                .build();
    }


    @SneakyThrows
    private void populateSettlementRecords(ModuleType moduleType, Long sessionId, String settlementDate, List<TransactionRecord> allRecords) {

        for (GlMaintenance gl : moduleType.getGlMaintenances()) {
            log.info("Reading Pesalink file — GL: {} ({}), session: {}, date: {}",
                    gl.getId(), gl.getGlName(), sessionId, settlementDate);

            FileProcessingResult result = transactionFilePreview.processReconciliationFileWithBalances(SourceType.SETTLEMENT, gl.getId(), settlementDate, sessionId, moduleType);

            if (result != null && result.getTransactions() != null) {
                allRecords.addAll(result.getTransactions());
                log.info("GL {} contributed {} records",
                        gl.getId(), result.getTransactions().size());
            }
        }
    }


    private List<Settlements> settlementsMapper(List<TransactionRecord> rawRecords, Date settlementDate, ModuleType moduleType, GlMaintenance glMaintenance, ModuleSession session) {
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
                                        .map(ldt -> Date.from(ldt.atZone(ZoneId.of("Africa/Nairobi")).toInstant()))
                                        .orElse(null)
                        )
                        .partTranType(txn.getTranType())
                        .transParticular(txn.getTranParticular())
                        .terminalNumber(txn.getChannel())
                        .glMaintenance(glMaintenance)
                        .moduleType(moduleType)
                        .session(session)
                        .build())
                .toList();
    }


    private List<ReviewRow> buildReviewRows(List<Settlements> entities, String settlementDate, ModuleType moduleType) {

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

            ReviewRow primary = buildRow(s, amount, currNo.getAndIncrement(), finCycle, periodCode, initDate, currency, s.getTransParticular());

            rows.add(primary);


            if ("D".equalsIgnoreCase(s.getTransactionType())) {
                BigDecimal chargeAmount = calculateChargeAmount(amount);
                ReviewRow charge = buildRow(s, chargeAmount, currNo.getAndIncrement(), finCycle, periodCode, initDate, currency, "Charges " + s.getTransParticular());
                rows.add(charge);
            }
        }

        return rows;
    }


    private ReviewRow buildRow(Settlements s, BigDecimal amount, int currNo, String finCycle, String periodCode, String initDate, String currency, String addlText) {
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


    private BigDecimal calculateChargeAmount(BigDecimal originalAmount) {
        // TODO: replace with actual charge logic when provided
        return BigDecimal.ZERO;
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

        BigDecimal netSettlement = totalCredits.subtract(totalDebits);

        return new ReviewSummary(totalCredits, totalDebits, netSettlement);
    }


    private Date parseSettlementDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (Exception e) {
            throw new RuntimeException("Invalid settlement date: " + dateStr, e);
        }
    }

    private String formatInitiationDate(String dateStr) {
        return LocalDate.parse(dateStr, INPUT_FMT).format(OUTPUT_FMT);
    }

    private String deriveFinCycle(String dateStr) {
        return "FY" + LocalDate.parse(dateStr, INPUT_FMT).getYear();
    }

    private String derivePeriodCode(String dateStr) {
        return LocalDate.parse(dateStr, INPUT_FMT).format(PERIOD_FMT);
    }
}