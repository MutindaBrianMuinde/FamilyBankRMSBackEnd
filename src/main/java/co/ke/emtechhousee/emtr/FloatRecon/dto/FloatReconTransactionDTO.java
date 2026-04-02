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
 * SOURCE  (float_core_record)  mapping:
 *   rrn                      ← floatRrn         (float store code)
 *   tranId                   ← floatGlCode
 *   tranParticular           ← superAgencyGlCode
 *   tranAmount               ← floatBalance
 *   currentSourceClosingBal  ← floatBalance
 *   currentDestinationClosingBal ← superAgencyBalance
 *   details                  ← branchName
 *   initiationTime           ← floatExtRrns     (ext store codes, info only)
 *   completionTime           ← superAgencyExtRrns
 *   exceptionReason          ← floatReconStatus + " | " + superAgencyReconStatus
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
    /** SOURCE → floatRrn (float store code) | DESTINATION → storeShortCode */
    private String        rrn;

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
    /** SOURCE → floatExtRrns (informational) | DESTINATION → startTimestamp */
    private String        initiationTime;

    // ── Frontend column: Completion Time ────────────────────────────────────
    /** SOURCE → superAgencyExtRrns (informational) | DESTINATION → endTimestamp */
    private String        completionTime;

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



