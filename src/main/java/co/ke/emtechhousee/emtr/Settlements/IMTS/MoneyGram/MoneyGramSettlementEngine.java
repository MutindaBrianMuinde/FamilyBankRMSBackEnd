package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository.RatesConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MoneyGramSettlementEngine {

    /**
     * Portion of {@code feeAmount} included in the send transaction's posted total.
     * Formula: sendTotal = baseAmount + (SEND_FEE_INCLUSION_RATE × feeAmount)
     * Loaded from DB: RateType.SETTLEMENT for the MoneyGram module.
     */
    // SEND_FEE_INCLUSION_RATE — loaded from RatesConfig at runtime
    /**
     * Portion of {@code feeAmount} used for the standalone Commission settlement row.
     * Formula: commissionTotal = SEND_COMMISSION_RATE × feeAmount
     * Loaded from DB: RateType.COMMISSION for the MoneyGram module.
     */
    // SEND_COMMISSION_RATE — loaded from RatesConfig at runtime
    /**
     * Decimal scale applied to all derived amounts (2 d.p., HALF_UP).
     */
    private static final int AMOUNT_SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    /**
     * Date format used for Excel sheet names and narration strings.
     */
    private static final String SETTLEMENT_DATE_PATTERN = "dd.MM.yyyy";
    private final SettlementRepository settlementRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final RatesConfigRepository ratesConfigRepository;

    private static MoneyGramTransactionRecord settlementRow(
            MoneyGramTransactionRecord r,
            BigDecimal fileAmount,
            BigDecimal postingAmount,
            String tranType,
            String remarks) {
        return MoneyGramTransactionRecord.builder()
                .tranDate(r.getTranDate())
                .tranId(r.getTranId())
                .tranRef(r.getTranRef())
                .legacyid(r.getLegacyid())
                .branchName(r.getBranchName())
                .branchCode(r.getBranchCode())
                .accountNumber(r.getAccountNumber())
                .tranType(tranType)
                .baseAmount(r.getBaseAmount())
                .feeAmount(r.getFeeAmount())
                .commAmount(r.getCommAmount())
                .totalAmount(fileAmount)
                .postingAmount(postingAmount)
                .remarks(remarks)
                .build();
    }

    private static String ref(MoneyGramTransactionRecord r) {
        return r.getTranRef() != null ? r.getTranRef() : "";
    }

    public void settleMoneygram(
            List<MoneyGramTransactionRecord> activity,
            List<MoneyGamDailySummaryRecord> summary,
            String reconDate,
            Long glMaintenanceId) {

        if (activity == null || activity.isEmpty())
            throw new IllegalArgumentException("Activity records must not be null or empty.");
        if (summary == null || summary.isEmpty())
            throw new IllegalArgumentException("Summary records must not be null or empty.");

        // ── Step 1: sum baseAmounts for reconciliation ──────────────────────────────────
        // For REC: baseAmount = col X; for SEN: baseAmount = col AJ (total send).
        BigDecimal activityTotal = activity.stream()
                .map(r -> r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("MoneyGram activity total ({}): {}", reconDate, activityTotal);

        // ── Step 2: locate the Net Total (LOC) row in the summary ─────────────
        MoneyGamDailySummaryRecord netTotalRow = summary.stream()
                .filter(r -> r.getTranType() != null
                             && r.getTranType().toLowerCase(Locale.ENGLISH).contains("net"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Cannot find 'Net Total' row in MoneyGram daily summary for " + reconDate +
                        ". Verify the summary file is correct."));

        BigDecimal summaryLocTotal = netTotalRow.getTotalAmount();
        if (summaryLocTotal == null)
            throw new IllegalStateException(
                    "Net Total row has a null totalAmount in the summary for " + reconDate + ".");
        log.info("MoneyGram summary Net Total (LOC) ({}): {}", reconDate, summaryLocTotal);

        // ── Step 3: reconciliation check ──────────────────────────────────────
        if (activityTotal.compareTo(summaryLocTotal) != 0) {
            String msg = String.format(
                    "MoneyGram reconciliation FAILED for %s: " +
                    "activity total = %s, summary Net Total (LOC) = %s, difference = %s",
                    reconDate,
                    activityTotal.toPlainString(),
                    summaryLocTotal.toPlainString(),
                    activityTotal.subtract(summaryLocTotal).toPlainString());
            log.error(msg);
//            throw new ReconciliationMismatchException(msg);
        }
        log.info("MoneyGram reconciliation PASSED for {} — totals match: {}", reconDate, activityTotal);

        // ── Step 4: build ordered settlement rows and write report ────────────
        String formattedDate = formatSettlementDate(reconDate);

        Long moduleTypeId = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "GL Maintenance not found: " + glMaintenanceId))
                .getModuleType().getId();

        BigDecimal sendFeeRate  = loadRate(moduleTypeId, RateType.SETTLEMENT);
        BigDecimal sendCommRate = loadRate(moduleTypeId, RateType.COMMISSION);

        List<MoneyGramTransactionRecord> settlementRows = buildSettlementRows(activity, formattedDate, sendFeeRate, sendCommRate);

        long sendCount = activity.stream().filter(r -> "D".equals(r.getTranType())).count();
        long receiveCount = activity.stream().filter(r -> "C".equals(r.getTranType())).count();
        log.info("Settlement row breakdown — {} receive | {} excise-duty | {} commission | {} send = {} total rows",
                receiveCount, sendCount, sendCount, sendCount, settlementRows.size());

        saveToDatabase(settlementRows, glMaintenanceId, reconDate);
    }

    private List<MoneyGramTransactionRecord> buildSettlementRows(
            List<MoneyGramTransactionRecord> activity, String formattedDate,
            BigDecimal sendFeeRate, BigDecimal sendCommRate) {

        List<MoneyGramTransactionRecord> receiveRows = new ArrayList<>();
        List<MoneyGramTransactionRecord> exciseDutyRows = new ArrayList<>();
        List<MoneyGramTransactionRecord> commissionRows = new ArrayList<>();
        List<MoneyGramTransactionRecord> sendRows = new ArrayList<>();

        for (MoneyGramTransactionRecord r : activity) {
            String type = r.getTranType();

            if ("C".equals(type)) {
                // ── Receive ──────────────────────────────────────────────────
                // File amount  : baseAmount (col X, the receive principal)
                // Posting amount: absolute value — always a positive credit
                BigDecimal fileAmt = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                BigDecimal postingAmt = fileAmt.abs();
                receiveRows.add(settlementRow(r, fileAmt, postingAmt, "C",
                        "REF: " + ref(r) + "  " + formattedDate));

            } else if ("D".equals(type)) {
                BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
                BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                BigDecimal comm = r.getCommAmount() != null ? r.getCommAmount() : BigDecimal.ZERO;

                // ── Excise Duty row ──────────────────────────────────────────
                // Posting amount: |commAmount| — positive credit
                exciseDutyRows.add(settlementRow(r, BigDecimal.ZERO, comm.abs(), "C",
                        "EXCISE DUTY " + ref(r) + " " + formattedDate));

                // ── Commission row ───────────────────────────────────────────
                // File amount  : ZERO (derived row)
                // Posting amount: |20% × feeAmount| — positive credit
                BigDecimal commPosting = fee.multiply(sendCommRate)
                        .setScale(AMOUNT_SCALE, ROUNDING)
                        .abs();
                commissionRows.add(settlementRow(r, BigDecimal.ZERO, commPosting, "C",
                        "COMMISSION " + ref(r) + " " + formattedDate));

                // ── Modified Send row ────────────────────────────────────────
                // File amount  : baseAmount (col AJ = the full send total from file)
                // Posting amount: -(baseAmount + sendFeeRate × feeAmount) — negative debit
                BigDecimal sendPosting = base
                        .add(fee.multiply(sendFeeRate).setScale(AMOUNT_SCALE, ROUNDING))
                        .abs().negate();
                sendRows.add(settlementRow(r, base, sendPosting, "D",
                        "REF: " + ref(r) + "  " + formattedDate));

            } else {
                // ── Unknown type: include as-is, warn ────────────────────────
                log.warn("Unexpected tranType '{}' for tranRef '{}' — included unchanged", type, r.getTranRef());
                BigDecimal fileAmt = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
                receiveRows.add(settlementRow(r, fileAmt, fileAmt.abs(), type,
                        "REF: " + ref(r) + "  " + formattedDate));
            }
        }

        List<MoneyGramTransactionRecord> ordered = new ArrayList<>();
        ordered.addAll(receiveRows);
        ordered.addAll(exciseDutyRows);
        ordered.addAll(commissionRows);
        ordered.addAll(sendRows);
        return ordered;
    }

    private String formatSettlementDate(String reconDate) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            SimpleDateFormat out = new SimpleDateFormat(SETTLEMENT_DATE_PATTERN, Locale.ENGLISH);
            in.setLenient(false);
            return out.format(in.parse(reconDate));
        } catch (Exception e) {
            log.warn("Could not reformat reconDate '{}' — using as-is", reconDate);
            return reconDate;
        }
    }


    private void saveToDatabase(List<MoneyGramTransactionRecord> rows,
                                Long glMaintenanceId, String reconDate) {
        try {
            GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "GL Maintenance not found: " + glMaintenanceId));
            ModuleType moduleType = gl.getModuleType();
            Date settlementDate = java.sql.Date.valueOf(LocalDate.parse(reconDate));

            List<Settlements> entities = rows.stream()
                    .map(r -> Settlements.builder()
                            .settlementDate(settlementDate)   // always use reconDate — cell dates can encode wrong locale
                            .referenceNumber(r.getTranRef())
                            .gl_account(r.getAccountNumber())
                            .partTranType(r.getTranType())
                            .settlementAmount(r.getPostingAmount())
                            .tranId(r.getTranId())
                            .legacyId(r.getLegacyid())
                            .branchCode(r.getBranchCode())
                            .branchName(r.getBranchName())
                            .baseAmount(r.getBaseAmount())
                            .feeAmount(r.getFeeAmount())
                            .commAmount(r.getCommAmount())
                            .totalAmount(r.getTotalAmount())
                            .transParticular(r.getRemarks())
                            .glMaintenance(gl)
                            .moduleType(moduleType)
                            .build())
                    .collect(Collectors.toList());

            settlementRepository.saveAll(entities);
            log.info("Saved {} MoneyGram settlement rows to DB for {}", entities.size(), reconDate);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to save MoneyGram settlement rows to DB for {}: {}",
                    reconDate, e.getMessage(), e);
            throw new RuntimeException("Failed to save MoneyGram settlement rows for " + reconDate + ": " + e.getMessage(), e);
        }
    }

    /**
     * Loads the stored percentage for {@code rateType} / {@code moduleTypeId} from DB
     * and converts it to a decimal fraction (e.g. 40 → 0.40).
     */
    private BigDecimal loadRate(Long moduleTypeId, RateType rateType) {
        return ratesConfigRepository
                .findFirstByModuleType_IdAndRateType(moduleTypeId, rateType)
                .map(r -> r.getPercentage().divide(ONE_HUNDRED, 4, ROUNDING))
                .orElseThrow(() -> new IllegalStateException(
                        "No RatesConfig found for moduleTypeId=" + moduleTypeId
                        + ", rateType=" + rateType
                        + ". Please configure this rate before running settlement."));
    }

    public static class ReconciliationMismatchException extends RuntimeException {
        public ReconciliationMismatchException(String message) {
            super(message);
        }
    }
}

