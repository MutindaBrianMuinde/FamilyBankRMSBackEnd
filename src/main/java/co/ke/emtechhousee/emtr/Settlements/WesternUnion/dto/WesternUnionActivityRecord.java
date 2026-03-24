package co.ke.emtechhousee.emtr.Settlements.WesternUnion.dto;

import lombok.*;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Represents a single transaction row from a Western Union Daily Activity XLSX file.
 *
 * Column layout (0-based):
 *  3  – account
 *  5  – mtcn
 *  7  – tranType   ("S" = Send, "P" = Pay/Receive)
 *  8  – tranDate
 *  12 – terminalId
 *  14 – baseAmount (Send); col 18 used instead when tranType = "P"
 *  15 – feeAmount  (Send only)
 *  16 – taxAmount  (Send only)
 *
 * Derived fields:
 *  remarks – "MTCN: {mtcn}  {tranDate dd.MM.yy}"
 */
@Data
@Builder
@ToString
@NoArgsConstructor
@AllArgsConstructor
public class WesternUnionActivityRecord {

    private Date       tranDate;
    private String     mtcn;
    private String     tranType;
    private String     terminalId;
    private String     account;
    private BigDecimal baseAmount;
    private BigDecimal feeAmount;
    private BigDecimal taxAmount;

    /** Derived: "MTCN: {mtcn}  {tranDate formatted as dd.MM.yy}" */
    private String     remarks;
}
