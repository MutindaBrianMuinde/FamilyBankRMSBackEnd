package co.ke.emtechhousee.emtr.FloatRecon.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * Unified DTO for FLOAT analytics transactions — fields are named to match
 * the frontend column map exactly so the same table component works for both
 * FLOAT and non-FLOAT modules without any frontend changes.
 *
 * NEW STRUCTURE (2024):
 * - Core files now come as two separate CSV files with consolidated balances
 * - Branch code is the primary key for matching
 * - M-Pesa stores are summed and stored as mpesaFloatTotal / mpesaSuperAgencyTotal
 * - Variances are pre-calculated and stored in core record
 *
 * SOURCE  (float_core_record)  mapping:
 *   rrn                      ← branchCode (as String)
 *   tranId                   ← floatGlCode (A01040003)
 *   tranParticular           ← superAgencyGlCode (A01040007)
 *   tranAmount               ← floatBalance (consolidated core balance)
 *   currentSourceClosingBal  ← floatBalance
 *   currentDestinationClosingBal ← superAgencyBalance
 *   details                  ← branchName
 *   initiationTime           ← mpesaFloatTotal (sum of all M-Pesa float stores)
 *   completionTime           ← mpesaSuperAgencyTotal (sum of all M-Pesa SA stores)
 *   exceptionReason          ← floatReconStatus + " | " + superAgencyReconStatus
 *   floatVariance            ← floatVariance (NEW - from core record)
 *   superAgencyVariance      ← superAgencyVariance (NEW - from core record)
 *
 * DESTINATION (float_tp_record) mapping:
 *   rrn                      ← storeShortCode
 *   receiptNo                ← receiptNumber
 *   tranParticular           ← accountTypeName
 *   tranAmount               ← balance
 *   currentSourceClosingBal  ← creditAmount
 *   currentDestinationClosingBal ← debitAmount
 *   details                  ← transactionPartyDetails
 *   initiationTime           ← startTimestamp
 *   completionTime           ← endTimestamp
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FloatReconTransactionDTO {

    // ── Always present ──────────────────────────────────────────────────────
    private Long          id;
    /** "SOURCE" or "DESTINATION" */
    private String        source;
    /** MATCHED / EXCEPTION */
    private String        status;
    private Date          reconDate;
    private LocalDateTime createdAt;
    private String        createdBy;

    // ── Frontend column: RRN ────────────────────────────────────────────────
    /** SOURCE → branchCode (as String) | DESTINATION → storeShortCode */
    private String        rrn;

    // ── Frontend column: Branch Code (NEW) ──────────────────────────────────
    /** SOURCE → branchCode | DESTINATION → null */
    private Integer       branchCode;

    // ── Frontend column: Tran ID ────────────────────────────────────────────
    /** SOURCE → floatGlCode | DESTINATION → null */
    private String        tranId;

    // ── Frontend column: Amount ─────────────────────────────────────────────
    /** SOURCE → floatBalance | DESTINATION → balance (closing float balance) */
    private BigDecimal    tranAmount;

    // ── Frontend column: Details ────────────────────────────────────────────
    /** SOURCE → branchName | DESTINATION → transactionPartyDetails */
    private String        details;

    // ── Frontend column: Receipt No ─────────────────────────────────────────
    /** SOURCE → null | DESTINATION → receiptNumber */
    private String        receiptNo;

    // ── Frontend column: Transaction Particular ─────────────────────────────
    /** SOURCE → superAgencyGlCode | DESTINATION → accountTypeName */
    private String        tranParticular;

    // ── Frontend column: Exception Reason ───────────────────────────────────
    /** SOURCE → "floatReconStatus | superAgencyReconStatus" | DESTINATION → null */
    private String        exceptionReason;

    // ── Frontend column: Initiation Time ────────────────────────────────────
    /** SOURCE → mpesaFloatTotal (informational) | DESTINATION → startTimestamp */
    private String        initiationTime;

    // ── Frontend column: Completion Time ────────────────────────────────────
    /** SOURCE → mpesaSuperAgencyTotal (informational) | DESTINATION → endTimestamp */
    private String        completionTime;

    // ── Float Variance (NEW) ────────────────────────────────────────────────
    /** SOURCE → floatBalance - mpesaFloatTotal | DESTINATION → null */
    private BigDecimal    floatVariance;

    // ── Super Agency Variance (NEW) ─────────────────────────────────────────
    /** SOURCE → superAgencyBalance - mpesaSuperAgencyTotal | DESTINATION → null */
    private BigDecimal    superAgencyVariance;

    // ── M-Pesa Float Total (NEW) ────────────────────────────────────────────
    /** SOURCE → sum of all M-Pesa float stores | DESTINATION → null */
    private BigDecimal    mpesaFloatTotal;

    // ── M-Pesa Super Agency Total (NEW) ─────────────────────────────────────
    /** SOURCE → sum of all M-Pesa SA stores | DESTINATION → null */
    private BigDecimal    mpesaSuperAgencyTotal;

    // ── Frontend column: Src. Bal ───────────────────────────────────────────
    /** SOURCE → floatBalance | DESTINATION → creditAmount */
    private BigDecimal    currentSourceClosingBal;

    // ── Frontend column: Dest. Bal ──────────────────────────────────────────
    /** SOURCE → superAgencyBalance | DESTINATION → debitAmount */
    private BigDecimal    currentDestinationClosingBal;

    // ── Frontend column: Has Stmt Files (not applicable for FLOAT, always false) ──
    private Boolean       hasMTs;

    // ── Frontend column: Stmt Acc No (not applicable for FLOAT) ─────────────
    private String        statementAccountNumber;

    // ── Frontend column: Aging (days since reconDate) ───────────────────────
    private Long          ageInDays;
}



