package co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion;

import co.ke.emtechhousee.emtr.Settlements.IMTS.EngineResult;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionActivityRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionCommissionRecord;
import co.ke.emtechhousee.emtr.Settlements.IMTS.WesternUnion.dto.WesternUnionSummaryRecord;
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
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Settlement engine for Western Union IMT transactions.
 *
 * <p>Three input sources are required:
 * <ol>
 *   <li><b>Activity file</b>  — per-transaction Send ("S") / Pay ("P") records</li>
 *   <li><b>Commission file</b> — agent commission totals per account</li>
 *   <li><b>Summary file</b>   — one LOC settlement row used for reconciliation</li>
 * </ol>
 *
 * <h3>Reconciliation</h3>
 * <pre>
 *   locTotal            = principleAmountLoc + chargesAmountLoc + fxAmountLoc   (summary)
 *   activitySettlement  = Σ settlementAmount  (P→baseAmount, S→base+fee+tax)   (activity)
 *   commissionTotal     = Σ totalCommission                                      (commission)
 *
 *   locTotal + activitySettlement + commissionTotal  must equal  0
 * </pre>
 *
 * <h3>Settlement report row order</h3>
 * <ol>
 *   <li>Pay (P) rows</li>
 *   <li>Excise Duty rows (one per Send, taxAmount)</li>
 *   <li>Commission FX Gain rows (45% of each totalCommission)</li>
 *   <li>Commission rows (45% of each totalCommission)</li>
 *   <li>Market Share lump-sum (10% of each totalCommission, accumulated into one row)</li>
 *   <li>Send (S) rows</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WesternUnionSettlementEngine {

    /**
     * Portion of {@code totalCommission} booked as FX Gain per commission record.
     * Loaded from DB: RateType.EXCHANGE for the WU module.
     */
    // COMM_FX_GAIN_RATE — loaded from RatesConfig at runtime
    /**
     * Portion of {@code totalCommission} booked as Comm Account per commission record.
     * Loaded from DB: RateType.COMMISSION for the WU module.
     */
    // COMM_ACCOUNT_RATE — loaded from RatesConfig at runtime
    // Note: Market Share (RateType.MARKET_SHARE) is also loaded from DB.
    // EXCHANGE + COMMISSION + MARKET_SHARE must equal 100.

    private static final int AMOUNT_SCALE = 2;
    private static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    // Note: market-share is derived as totalAbs - fxGain - commAmt (exact remainder, avoids rounding drift).

    private static final String ACCOUNTING_FORMAT = "#,##0.00_);(#,##0.00)";
    private static final String PLAIN_AMOUNT_FORMAT = "#,##0.00";
    private static final String SETTLEMENT_DATE_PATTERN = "dd.MM.yyyy";
    private final SettlementRepository settlementRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final RatesConfigRepository ratesConfigRepository;
    private final SettlementGlConfigRepository settlementGlConfigRepository;

    private static BigDecimal computeSettlementAmount(WesternUnionActivityRecord r) {
        BigDecimal base = r.getBaseAmount() != null ? r.getBaseAmount() : BigDecimal.ZERO;
        String type = r.getTranType();
        if ("P".equalsIgnoreCase(type)) {
            return base.abs();
        } else if ("S".equalsIgnoreCase(type)) {
            BigDecimal fee = r.getFeeAmount() != null ? r.getFeeAmount() : BigDecimal.ZERO;
            BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount() : BigDecimal.ZERO;
            return base.abs().add(fee.abs()).add(tax.abs()).negate();
        } else {
            log.warn("Unknown WU tranType '{}' for MTCN '{}' — treating settlementAmount as baseAmount",
                    type, r.getMtcn());
            return base;
        }
    }

    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return BigDecimal.ZERO;
        if (a == null) return b;
        if (b == null) return a;
        return a.add(b);
    }

    private static String mtcn(WesternUnionActivityRecord r) {
        return r.getMtcn() != null ? r.getMtcn() : "";
    }


    public EngineResult settleWesternUnion(List<WesternUnionActivityRecord> activity, List<WesternUnionCommissionRecord> commission, List<WesternUnionSummaryRecord> summary,
                                         String reconDate, Long glMaintenanceId) throws ResourceNotFoundException {

        if (activity == null || activity.isEmpty())
            throw new IllegalArgumentException("WU activity records must not be null or empty.");
        if (commission == null || commission.isEmpty())
            throw new IllegalArgumentException("WU commission records must not be null or empty.");
        if (summary == null || summary.isEmpty())
            throw new IllegalArgumentException("WU summary records must not be null or empty.");

        String formattedDate = formatSettlementDate(reconDate);

        List<WesternUnionActivityRecord> enriched = deriveSettlementAmounts(activity, formattedDate);

        // Load GL first so we can access tolerance and module type
        GlMaintenance gl = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "GL Maintenance not found: " + glMaintenanceId));
        Long moduleTypeId = gl.getModuleType().getId();

        BigDecimal netDiff = reconcile(enriched, commission, summary, reconDate);
        BigDecimal fxVariance = BigDecimal.ZERO;
        BigDecimal pendingVariance = BigDecimal.ZERO;
        if (netDiff.compareTo(BigDecimal.ZERO) != 0) {
            BigDecimal tolerance = gl.getTolerance();
            // null tolerance = no upper limit; any non-zero netDiff is absorbed into market share
            boolean withinTolerance = (tolerance == null) || (netDiff.abs().compareTo(tolerance) <= 0);
            if (withinTolerance) {
                log.info("WU {}: netDiff {} within tolerance {} — applying to market share row",
                        reconDate, netDiff, tolerance);
                fxVariance = netDiff.negate();
            } else {
                log.warn("WU {}: netDiff {} exceeds tolerance {} — registering as PENDING SETTLEMENT",
                        reconDate, netDiff, tolerance);
                pendingVariance = netDiff.negate();
            }
        }

        BigDecimal fxGainPct = loadRatePct(moduleTypeId, RateType.EXCHANGE);
        BigDecimal commPct = loadRatePct(moduleTypeId, RateType.COMMISSION);
        BigDecimal mktPct = loadRatePct(moduleTypeId, RateType.MARKET_SHARE);

        BigDecimal rateSum = fxGainPct.add(commPct).add(mktPct);
        if (rateSum.compareTo(ONE_HUNDRED) != 0) {
            throw new IllegalStateException(String.format(
                    "WU commission rates must sum to 100 for moduleTypeId=%d, but EXCHANGE(%.4f) "
                    + "+ COMMISSION(%.4f) + MARKET_SHARE(%.4f) = %.4f",
                    moduleTypeId,
                    fxGainPct, commPct, mktPct, rateSum));
        }

        BigDecimal fxGainRate = fxGainPct.divide(ONE_HUNDRED, 4, ROUNDING);
        BigDecimal commRate = commPct.divide(ONE_HUNDRED, 4, ROUNDING);

        List<WuSettlementRow> rows = buildSettlementRows(enriched, commission, formattedDate, fxGainRate, commRate, fxVariance);

        // If variance exceeded tolerance, append a PENDING SETTLEMENT row mapped to the MARKETING GL.
        // The remarks prefix "PENDING SETTLEMENT" is resolved to ConfigType.MARKETING in resolveGlAccount.
        if (pendingVariance.compareTo(BigDecimal.ZERO) != 0) {
            String pendingTranType = pendingVariance.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D";
            rows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    pendingVariance,
                    pendingTranType,
                    "", "000",
                    "PENDING WU SETTLEMENT " + formattedDate));
        }

        saveToDatabase(rows, glMaintenanceId, reconDate);
        return new EngineResult(fxVariance, pendingVariance);
    }

    private List<WesternUnionActivityRecord> deriveSettlementAmounts(
            List<WesternUnionActivityRecord> activity, String formattedDate) {

        List<WesternUnionActivityRecord> result = new ArrayList<>(activity.size());
        for (WesternUnionActivityRecord r : activity) {
            BigDecimal settAmt = computeSettlementAmount(r);
            String narration = "MTCN: " + mtcn(r) + "  " + formattedDate;
            result.add(WesternUnionActivityRecord.builder()
                    .tranDate(r.getTranDate())
                    .mtcn(r.getMtcn())
                    .tranType(r.getTranType())
                    .terminalId(r.getTerminalId())
                    .account(r.getAccount())
                    .branchCode(r.getBranchCode())
                    .baseAmount(r.getBaseAmount())
                    .feeAmount(r.getFeeAmount())
                    .taxAmount(r.getTaxAmount())
                    .settlementAmount(settAmt)
                    .remarks(narration)
                    .build());
        }
        return result;
    }

    private BigDecimal reconcile(
            List<WesternUnionActivityRecord> activity,
            List<WesternUnionCommissionRecord> commission,
            List<WesternUnionSummaryRecord> summary,
            String reconDate) {

        // Sum summary LOC columns (single row — principle + charges + fx)
        BigDecimal locTotal = summary.stream()
                .map(r -> safeAdd(safeAdd(r.getPrincipleAmountLoc(), r.getChargesAmountLoc()),
                        r.getFxAmountLoc()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU summary LOC total ({}): {}", reconDate, locTotal);

        // Sum activity settlement amounts (signs respected: Pay +ve, Send -ve)
        BigDecimal activityTotal = activity.stream()
                .map(r -> r.getSettlementAmount() != null ? r.getSettlementAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU activity settlement total ({}): {}", reconDate, activityTotal);

        // Sum excise duty amounts from Send records (taxAmount, always taken as absolute/positive)
        BigDecimal exciseDutyTotal = activity.stream()
                .filter(r -> "S".equalsIgnoreCase(r.getTranType()))
                .map(r -> r.getTaxAmount() != null ? r.getTaxAmount().abs() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU excise duty total ({}): {}", reconDate, exciseDutyTotal);

        // Sum commission total commissions
        BigDecimal commissionTotal = commission.stream()
                .map(r -> r.getTotalCommission() != null ? r.getTotalCommission() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        log.info("WU commission total ({}): {}", reconDate, commissionTotal);

        BigDecimal netDiff = locTotal.add(activityTotal).add(exciseDutyTotal).add(commissionTotal)
                .setScale(AMOUNT_SCALE, ROUNDING);
        log.info("WU reconciliation net diff ({}): {} (should be 0)", reconDate, netDiff);

        log.info("WU reconciliation net diff ({}): {} (expected 0)", reconDate, netDiff);
        return netDiff;
    }

    /**
     * Row order:
     * 1. Pay (P) rows
     * 2. Excise Duty rows (one per Send)
     * 3. Commission FX Gain rows (one per commission record, 45%)
     * 4. Commission rows (one per commission record, 45%)
     * 5. Market Share lump sum (one row, 10% accumulated from all records)
     * 6. Send (S) rows
     */
    private List<WuSettlementRow> buildSettlementRows(List<WesternUnionActivityRecord> activity, List<WesternUnionCommissionRecord> commission,
                                                      String formattedDate, BigDecimal fxGainRate, BigDecimal commRate, BigDecimal fxVariance) {

        List<WuSettlementRow> payRows = new ArrayList<>();
        List<WuSettlementRow> exciseDutyRows = new ArrayList<>();
        List<WuSettlementRow> fxGainRows = new ArrayList<>();
        List<WuSettlementRow> commRows = new ArrayList<>();
        List<WuSettlementRow> sendRows = new ArrayList<>();

        // ── Activity rows ─────────────────────────────────────────────────────
        for (WesternUnionActivityRecord r : activity) {
            String type = r.getTranType() != null ? r.getTranType().toUpperCase(Locale.ENGLISH) : "";
            BigDecimal sett = r.getSettlementAmount() != null ? r.getSettlementAmount() : BigDecimal.ZERO;

            if ("P".equals(type)) {
                // Pay: fileAmount = settlementAmount as-is; postingAmount = abs [credit]
                payRows.add(new WuSettlementRow(
                        mtcn(r), r.getTerminalId(),
                        sett,
                        sett.abs(),
                        "C", r.getAccount(),
                        r.getBranchCode(),
                        "MTCN: " + mtcn(r) + "  " + formattedDate));

            } else if ("S".equals(type)) {
                BigDecimal tax = r.getTaxAmount() != null ? r.getTaxAmount() : BigDecimal.ZERO;

                // Excise Duty: fileAmount = 0 (derived); postingAmount = |taxAmount| [credit]
                exciseDutyRows.add(new WuSettlementRow(
                        mtcn(r), r.getTerminalId(),
                        BigDecimal.ZERO,
                        tax.abs(),
                        "C", r.getAccount(),
                        r.getBranchCode(),
                        "EXCISE DUTY " + mtcn(r) + " " + formattedDate));

                // Send: fileAmount = settlementAmount as-is; postingAmount = -|settlementAmount| [debit]
                sendRows.add(new WuSettlementRow(
                        mtcn(r), r.getTerminalId(),
                        sett,
                        sett.abs().negate(),
                        "D", r.getAccount(),
                        r.getBranchCode(),
                        "MTCN: " + mtcn(r) + "  " + formattedDate));

            } else {
                log.warn("Unknown WU tranType '{}' for MTCN '{}' — skipped in settlement rows", type, r.getMtcn());
            }
        }

        // ── Commission rows ───────────────────────────────────────────────────
        BigDecimal mktShareAccumulator = BigDecimal.ZERO;

        for (WesternUnionCommissionRecord c : commission) {
            BigDecimal total = c.getTotalCommission() != null ? c.getTotalCommission() : BigDecimal.ZERO;
            String account = c.getAccount() != null ? c.getAccount() : "";

            BigDecimal totalAbs = total.abs();

            // FX Gain: fxGainRate % of totalCommission [absolute, credit]
            BigDecimal fxGain = totalAbs.multiply(fxGainRate).setScale(AMOUNT_SCALE, ROUNDING);
            fxGainRows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    fxGain,
                    "C", account, c.getBranchCode(),
                    "COMM FXGAIN " + formattedDate));

            // Comm Account: commRate % of totalCommission [absolute, credit]
            BigDecimal commAmt = totalAbs.multiply(commRate).setScale(AMOUNT_SCALE, ROUNDING);
            commRows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    commAmt,
                    "C", account, c.getBranchCode(),
                    "COMM " + formattedDate));

            // Market Share: remainder = totalAbs - fxGain - commAmt (avoids rounding drift)
            BigDecimal mktShareThis = totalAbs.subtract(fxGain).subtract(commAmt);
            mktShareAccumulator = mktShareAccumulator.add(mktShareThis);
        }

        // Market Share lump sum: one row for the full accumulated amount [absolute, credit]
        // fxVariance is added here: positive = extra gain absorbed, negative = loss offset
        if (!commission.isEmpty()) {
            mktShareAccumulator = mktShareAccumulator.add(fxVariance);
            commRows.add(new WuSettlementRow(
                    "", "",
                    BigDecimal.ZERO,
                    mktShareAccumulator.abs(),
                    "C", "", "000",
                    "COMM MktShare " + formattedDate));
        }

        // ── Assemble in required order ────────────────────────────────────────
        List<WuSettlementRow> ordered = new ArrayList<>();
        ordered.addAll(payRows);
        ordered.addAll(exciseDutyRows);
        ordered.addAll(fxGainRows);
        ordered.addAll(commRows);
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
            log.warn("Could not reformat WU reconDate '{}' — using as-is", reconDate);
            return reconDate;
        }
    }

    private void saveToDatabase(List<WuSettlementRow> rows, Long glMaintenanceId, String reconDate) {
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
                            .referenceNumber(r.ref())
                            .gl_account(resolveGlAccount(r.remarks(), accountMap, moduleType.getModuleName()))
                            .accountNumber(r.account())  // agent/branch account from source file
                            .branchCode(r.branchCode)
                            .partTranType(r.tranType())
                            .settlementAmount(r.postingAmount())
                            // fileAmount → totalAmount (zero for derived rows stored as null)
                            .totalAmount(r.fileAmount() != null
                                         && r.fileAmount().compareTo(BigDecimal.ZERO) != 0
                                    ? r.fileAmount() : null)
                            .terminalNumber(r.terminalId())
                            .transParticular(r.remarks())
                            .glMaintenance(gl)
                            .moduleType(moduleType)
                            .build())
                    .collect(Collectors.toList());

            settlementRepository.saveAll(entities);
            log.info("Saved {} WU settlement rows to DB for {}", entities.size(), reconDate);
        } catch (ResourceNotFoundException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to save WU settlement rows to DB for {}: {}",
                    reconDate, e.getMessage(), e);
            throw new RuntimeException("Failed to save WU settlement rows for " + reconDate + ": " + e.getMessage(), e);
        }
    }

    /**
     * Loads all approved SettlementGlConfigs for the module into a ConfigType → glAccount map.
     * WU requires at minimum: SETTLEMENT, EXCHANGE, EXCESS_DUTY, COMMISSION, MARKETING.
     */
    private Map<ConfigType, String> loadAccountMap(ModuleType moduleType) {
        Map<ConfigType, String> map = new EnumMap<>(ConfigType.class);
        settlementGlConfigRepository.findByModuleType_Id(moduleType.getId()).stream()
                .filter(c -> c.getApprovalStatus() == ApprovalStatus.APPROVED)
                .forEach(c -> map.put(c.getConfigType(), c.getGlAccount()));

        if (!map.containsKey(ConfigType.SETTLEMENT)) {
            throw new ResourceNotFoundException(
                    "No approved SETTLEMENT GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve a Settlement account before processing.");
        }
        if (!map.containsKey(ConfigType.EXCHANGE)) {
            throw new ResourceNotFoundException(
                    "No approved EXCHANGE FX GAIN GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve a Settlement account before processing.");
        }
        if (!map.containsKey(ConfigType.EXCISE_DUTY)) {
            throw new ResourceNotFoundException(
                    "No approved EXCESS_DUTY GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve an Excise Duty account before processing.");
        }
        if (!map.containsKey(ConfigType.COMMISSION)) {
            throw new ResourceNotFoundException(
                    "No approved COMMISSION GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve a Commission account before processing.");
        }
        if (!map.containsKey(ConfigType.MARKETING)) {
            throw new ResourceNotFoundException(
                    "No approved MARKETING GL Config found for module '" + moduleType.getModuleName()
                    + "'. Please configure and approve a Marketing (Market Share) account before processing.");
        }
        return map;
    }

    private String resolveGlAccount(String remarks, Map<ConfigType, String> accountMap, String moduleName) {
        ConfigType type;
        if (remarks != null && remarks.startsWith("EXCISE DUTY")) {
            type = ConfigType.EXCISE_DUTY;
        } else if (remarks != null && remarks.startsWith("COMM FXGAIN")) {
            type = ConfigType.EXCHANGE;
        } else if (remarks != null && remarks.startsWith("COMM MktShare")) {
            type = ConfigType.MARKETING;
        } else if (remarks != null && remarks.startsWith("COMM ")) {
            type = ConfigType.COMMISSION;
        } else if (remarks != null && remarks.startsWith("PENDING SETTLEMENT")) {
            type = ConfigType.MARKETING;
        } else {
            type = ConfigType.SETTLEMENT;
        }
        String account = accountMap.get(type);
        if (account == null) {
            throw new ResourceNotFoundException(
                    "No approved " + type + " GL Config found for module '" + moduleName
                    + "'. Please configure and approve this account before processing.");
        }
        return account;
    }

    /**
     * Loads the stored percentage (e.g. 45) for {@code rateType} / {@code moduleTypeId} from DB.
     * Returns the raw percentage value — divide by 100 at the call site to get a decimal rate.
     */
    private BigDecimal loadRatePct(Long moduleTypeId, RateType rateType) {
        return ratesConfigRepository
                .findFirstByModuleType_IdAndRateType(moduleTypeId, rateType)
                .map(r -> r.getPercentage())
                .orElseThrow(() -> new IllegalStateException(
                        "No RatesConfig found for moduleTypeId=" + moduleTypeId
                        + ", rateType=" + rateType
                        + ". Please configure this rate before running settlement."));
    }

    record WuSettlementRow(
            String ref,
            String terminalId,
            BigDecimal fileAmount,
            BigDecimal postingAmount,
            String tranType,
            String account,
            String branchCode,
            String remarks) {
    }

    public static class ReconciliationMismatchException extends RuntimeException {
        public ReconciliationMismatchException(String message) {
            super(message);
        }
    }
}
