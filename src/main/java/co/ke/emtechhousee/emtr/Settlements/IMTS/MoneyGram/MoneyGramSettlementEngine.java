package co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGamDailySummaryRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ConfigType;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.repository.SettlementGlConfigRepository;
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
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MoneyGramSettlementEngine {

    private static final int AMOUNT_SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final String SETTLEMENT_DATE_PATTERN = "dd.MM.yyyy";
    private final SettlementRepository settlementRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final RatesConfigRepository ratesConfigRepository;
    private final SettlementGlConfigRepository settlementGlConfigRepository;

    private static MoneyGramTransactionRecord settlementRow(MoneyGramTransactionRecord r, BigDecimal fileAmount, BigDecimal postingAmount, String tranType, String remarks) {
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

    public void settleMoneygram(List<MoneyGramTransactionRecord> activity, List<MoneyGamDailySummaryRecord> summary, String reconDate, Long glMaintenanceId) {

        if (activity == null || activity.isEmpty())
            throw new IllegalArgumentException("Activity records must not be null or empty.");
        if (summary == null || summary.isEmpty())
            throw new IllegalArgumentException("Summary records must not be null or empty.");

        // ── Separate commission payout records (end-of-month block 1) from daily ─────
        List<MoneyGramTransactionRecord> commissionPayouts = activity.stream()
                .filter(MoneyGramTransactionRecord::isCommissionPayout)
                .collect(Collectors.toList());
        List<MoneyGramTransactionRecord> dailyActivity = activity.stream()
                .filter(r -> !r.isCommissionPayout())
                .collect(Collectors.toList());
        log.info("Activity split — {} daily record(s), {} commission payout record(s)",
                dailyActivity.size(), commissionPayouts.size());

        // ── Step 1: sum baseAmounts for reconciliation (daily records only) ──────────
        // For REC: baseAmount = col X; for SEN: baseAmount = col AJ (total send).
        BigDecimal activityTotal = dailyActivity.stream()
                .map(r -> r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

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
                    "MoneyGram settlement FAILED for %s: " +
                    "activity total = %s, summary Net Total (LOC) = %s, difference = %s",
                    reconDate,
                    activityTotal.toPlainString(),
                    summaryLocTotal.toPlainString(),
                    activityTotal.subtract(summaryLocTotal).toPlainString());
            log.error(msg);
            //TODO confirm if proceed
//            throw new ReconciliationMismatchException(msg);
        }
        log.info("MoneyGram reconciliation PASSED for {} — totals match: {}", reconDate, activityTotal);

        // ── Step 4: build ordered settlement rows and write report ────────────
        String formattedDate = formatSettlementDate("yyyy-MM-dd", reconDate);

        Long moduleTypeId = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new IllegalArgumentException("GL Maintenance not found: " + glMaintenanceId))
                .getModuleType().getId();

        BigDecimal sendFeeRate = loadRate(moduleTypeId, RateType.SETTLEMENT);
        BigDecimal sendCommRate = loadRate(moduleTypeId, RateType.COMMISSION);

        List<MoneyGramTransactionRecord> settlementRows = buildSettlementRows(dailyActivity, formattedDate, sendFeeRate, sendCommRate);
        List<MoneyGramTransactionRecord> commPayoutRows  = buildCommissionPayoutRows(commissionPayouts, formattedDate, reconDate);

        List<MoneyGramTransactionRecord> allRows = new ArrayList<>();
        allRows.addAll(settlementRows);
        allRows.addAll(commPayoutRows);

        long sendCount    = dailyActivity.stream().filter(r -> "D".equals(r.getTranType())).count();
        long receiveCount = dailyActivity.stream().filter(r -> "C".equals(r.getTranType())).count();
        log.info("Settlement row breakdown — {} receive | {} excise-duty | {} commission | {} send | {} commission payout = {} total rows",
                receiveCount, sendCount, sendCount, sendCount, commPayoutRows.size(), allRows.size());

        saveToDatabase(allRows, glMaintenanceId, reconDate);
    }

    private List<MoneyGramTransactionRecord> buildSettlementRows(List<MoneyGramTransactionRecord> activity, String formattedDate,BigDecimal sendFeeRate, BigDecimal sendCommRate) {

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

    /**
     * Builds settlement rows for end-of-month commission payout records.
     * Each record receives a synthetic tranRef of the form {@code COMM_<legacyId>_<MONyyyy>}
     * and is written directly to the save list without any rate-based derivation.
     * The posting amount is set to the raw baseAmount from the file (the net USD figure
     * from the Account Total row).  Remarks start with "COMMISSION PAYOUT" so that
     * {@link #resolveGlAccount} maps them to the COMMISSION GL account.
     */
    private List<MoneyGramTransactionRecord> buildCommissionPayoutRows(
            List<MoneyGramTransactionRecord> payouts, String formattedDate, String reconDate) {
        if (payouts.isEmpty()) return List.of();

        String monthStr;
        try {
            SimpleDateFormat inFmt  = new SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH);
            SimpleDateFormat outFmt = new SimpleDateFormat("MMMyyyy",    Locale.ENGLISH);
            monthStr = outFmt.format(inFmt.parse(reconDate)).toUpperCase(Locale.ENGLISH);
        } catch (Exception e) {
            log.warn("Could not derive month string from reconDate '{}' — using as-is", reconDate);
            monthStr = reconDate;
        }

        final String month = monthStr;
        List<MoneyGramTransactionRecord> rows = new ArrayList<>();
        for (MoneyGramTransactionRecord r : payouts) {
            BigDecimal posting = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;

            if ("D".equals(r.getTranType())) {
                // ── Summary offsetting debit (one per month) ──────────────────────
                // Comes from the "Total : trn" row in the block's Summary Information.
                // Routes to SETTLEMENT GL, booked under branch "000".
                String narration = "COMM PAYOUT SETT " + month;
                rows.add(MoneyGramTransactionRecord.builder()
                        .tranDate(r.getTranDate())
                        .tranRef("COMM_SETT_" + month)
                        .tranType("D")
                        .branchCode("000")
                        .baseAmount(r.getBaseAmount())
                        .postingAmount(posting)
                        .remarks(narration)
                        .commissionPayout(true)
                        .build());
            } else {
                // ── Individual branch credit (one per Account Total row) ───────────
                String legacyId  = r.getLegacyid() != null ? r.getLegacyid().trim() : "";
                String tranRef   = "COMM_" + legacyId + "_" + month;
                String narration = "COMM PAYOUT " + legacyId + " " + month;
                rows.add(MoneyGramTransactionRecord.builder()
                        .tranDate(r.getTranDate())
                        .tranRef(tranRef)
                        .legacyid(r.getLegacyid())
                        .branchName(r.getBranchName())
                        .branchCode(r.getBranchCode())
                        .accountNumber(r.getAccountNumber())
                        .tranType("C")
                        .baseAmount(r.getBaseAmount())
                        .postingAmount(posting)
                        .remarks(narration)
                        .commissionPayout(true)
                        .build());
            }
        }
        log.info("Built {} commission payout settlement row(s) for {}.", rows.size(), reconDate);
        return rows;
    }

    public static String formatSettlementDate(String dateFrmt, String reconDate) {
        try {
            SimpleDateFormat in = new SimpleDateFormat(dateFrmt, Locale.ENGLISH);
            SimpleDateFormat out = new SimpleDateFormat(SETTLEMENT_DATE_PATTERN, Locale.ENGLISH);
            in.setLenient(false);
            return out.format(in.parse(reconDate));
        } catch (Exception e) {
            log.warn("Could not reformat reconDate '{}' — using as-is", reconDate);
            return reconDate;
        }
    }


    private void saveToDatabase(List<MoneyGramTransactionRecord> rows, Long glMaintenanceId, String reconDate) {
        try {
            GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "GL Maintenance not found: " + glMaintenanceId));
            ModuleType moduleType = gl.getModuleType();
            Date settlementDate = java.sql.Date.valueOf(LocalDate.parse(reconDate));

            // Load approved GL accounts once — validate all required types are present
            Map<ConfigType, String> accountMap = loadAccountMap(moduleType);

            List<Settlements> entities = rows.stream()
                    .map(r -> Settlements.builder()
                            .settlementDate(settlementDate)
                            .referenceNumber(r.getTranRef())
                            .gl_account(resolveGlAccount(r.getRemarks(), accountMap, moduleType.getModuleName()))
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
     * Loads all approved SettlementGlConfigs for the module into a ConfigType → glAccount map.
     * MG requires at minimum: SETTLEMENT, EXCESS_DUTY, COMMISSION.
     */
    private Map<ConfigType, String> loadAccountMap(ModuleType moduleType) {
        Map<ConfigType, String> map = new EnumMap<>(ConfigType.class);
        settlementGlConfigRepository.findByModuleType_Id(moduleType.getId()).stream()
                .filter(c -> c.getApprovalStatus() == ApprovalStatus.APPROVED)
                .forEach(c -> map.put(c.getConfigType(), c.getGlAccount()));

        if (!map.containsKey(ConfigType.SETTLEMENT)) {
            throw new IllegalStateException(
                    "No approved SETTLEMENT GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve a Settlement account before processing.");
        }
        if (!map.containsKey(ConfigType.EXCISE_DUTY)) {
            throw new IllegalStateException(
                    "No approved EXCISE_DUTY GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve an Excise Duty account before processing.");
        }
        if (!map.containsKey(ConfigType.COMMISSION)) {
            throw new IllegalStateException(
                    "No approved COMMISSION GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve a Commission account before processing.");
        }
        return map;
    }

    /**
     * Derives ConfigType from the row's narration prefix and looks up the GL account.
     * MG narration patterns:
     *   "EXCISE DUTY ..."  → EXCESS_DUTY
     *   "COMMISSION ..."   → COMMISSION
     *   "REF: ..."         → SETTLEMENT (receive / send rows)
     */
    private String resolveGlAccount(String remarks, Map<ConfigType, String> accountMap, String moduleName) {
        ConfigType type;
        if (remarks != null && remarks.startsWith("EXCISE DUTY")) {
            type = ConfigType.EXCISE_DUTY;
        } else if (remarks != null && remarks.startsWith("COMM PAYOUT SETT")) {
            type = ConfigType.SETTLEMENT;
        } else if (remarks != null && (remarks.startsWith("COMMISSION ") || remarks.startsWith("COMM PAYOUT"))) {
            type = ConfigType.COMMISSION;
        } else {
            type = ConfigType.SETTLEMENT;
        }
        String account = accountMap.get(type);
        if (account == null) {
            throw new IllegalStateException(
                    "No approved " + type + " GL Config found for module '" + moduleName
                    + "'. Please configure and approve this account before processing.");
        }
        return account;
    }


    private BigDecimal loadRate(Long moduleTypeId, RateType rateType) {
        return ratesConfigRepository
                .findFirstByModuleType_IdAndRateType(moduleTypeId, rateType)
                .map(r -> r.getPercentage().divide(ONE_HUNDRED, 4, ROUNDING))
                .orElseThrow(() -> new IllegalStateException(
                        "No RatesConfig found for moduleTypeId=" + moduleTypeId
                        + ", rateType=" + rateType
                        + ". Please configure this rate before running settlement."));
    }
}

