package co.ke.emtechhousee.emtr.Settlements.visa.readers;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads VSS-110, VSS-120 and VSS-210 Visa settlement report files.
 *
 * Each parsed {@link Settlements} row is stamped with the full header metadata
 * of the report block it came from:
 *
 *   reportingFor     → value after "REPORTING FOR:"   e.g. "1000557580 SUMM 423932"
 *   rollupTo         → value after "ROLLUP TO:"        e.g. "9000337452 FAMILY BANK LIM"
 *   fundsXferEntity  → value after "FUNDS XFER ENTITY:" e.g. "9000337452 FAMILY BANK LIM"
 *   procDate         → value after "PROC DATE:"        e.g. "04MAR26"
 *   reportDate       → value after "REPORT DATE:"      e.g. "04MAR26"
 *   settlementDate   → same as procDate (kept for backward compatibility)
 *
 * All other column mappings remain unchanged:
 *   fileName         → passed-in tag  (VSS_morning / VSS_afternoon)
 *   transactionType  → reportNumber   (e.g. "VSS-110")
 *   transParticular  → "reportNumber | reportName | label | amount"
 *   referenceNumber  → row label / subcategory
 *   settlementAmount → net amount
 *   currency         → settlement currency
 *   partTranType     → DR / CR
 *   terminalNumber   → fileName tag
 */
@Slf4j
@Component
public class VssReportReader {

    // ── Patterns ──────────────────────────────────────────────────────────────

    /** Matches a numeric amount token, optionally suffixed CR or DB */
    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile("^-?[0-9]+[\\d,]*[\\.]?[\\d]*(DB|CR)?$");

    /** Three-amount summary line: label  credit  debit  total */
    private static final Pattern THREE_AMOUNT_PATTERN =
            Pattern.compile("^(.*?)\\s{2,}(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s*$");

    /** VSS-110 line with count: label  count  credit  debit  total */
    private static final Pattern COUNT_THREE_AMOUNT_PATTERN =
            Pattern.compile("^(.*?)\\s{2,}(\\d+)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s*$");

    /** VSS-210 line: label + 5 amounts (settl-intercg, settl-conv, clr-intercg, clr-conv, fx) */
    private static final Pattern VSS210_PATTERN =
            Pattern.compile("^(.*?)\\s{2,}(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s*$");

    /** VSS-120 transaction amount line */
    private static final Pattern VSS120_AMT_PATTERN =
            Pattern.compile("(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s*$");

    // ── Header metadata holder ────────────────────────────────────────────────

    /**
     * Carries the five header fields parsed from the top of every report block.
     * One instance is created per block and passed down to every builder call
     * so that every {@link Settlements} row is stamped with its parent header.
     */
    private static class ReportHeader {
        /** Full value of "REPORTING FOR:" — e.g. "1000557580 SUMM 423932" */
        String reportingFor    = "-";
        /** Full value of "ROLLUP TO:" — e.g. "9000337452 FAMILY BANK LIM" */
        String rollupTo        = "-";
        /** Full value of "FUNDS XFER ENTITY:" — e.g. "9000337452 FAMILY BANK LIM" */
        String fundsXferEntity = "-";
        /** Processing date from "PROC DATE:" — e.g. "04MAR26" */
        String procDate        = "-";
        /** Report date from "REPORT DATE:" — e.g. "04MAR26" */
        String reportDate      = "-";
    }

    // ── Public entry point ────────────────────────────────────────────────────

    /**
     * Read a VSS text file and return all parsed {@link Settlements} records.
     *
     * @param filePath      absolute path to the VSS file
     * @param fileName      display tag — "VSS_morning" or "VSS_afternoon"
     * @param moduleType    linked module
     * @param glMaintenance linked GL
     */
    public List<Settlements> read(String filePath, String fileName,
                                  ModuleType moduleType, GlMaintenance glMaintenance) throws IOException {

        List<String> lines = Files.readAllLines(Paths.get(filePath));
        List<Settlements> results = new ArrayList<>();
        ListIterator<String> iter = lines.listIterator();

        String reportNumber       = null;
        String reportName         = "-";
        String settlementCurrency = null;
        String clearingCurrency   = null;

        while (iter.hasNext()) {
            String line = nextLine(iter);
            if (line == null) continue;

            // ── Detect report page boundary ───────────────────────────────
            if (!line.contains("REPORT ID:")) continue;

            // Extract report number (second token split by 2+ spaces)
            String[] parts = line.split("\\s{2,}");
            if (parts.length < 2) continue;
            reportNumber = parts[1].trim();

            // We only handle VSS-110, VSS-120, VSS-210
            if (!reportNumber.contains("110")
                    && !reportNumber.contains("120")
                    && !reportNumber.contains("210")) {
                log.debug("[VssReportReader] Skipping report {}", reportNumber);
                continue;
            }

            log.info("[VssReportReader] [{}] Processing report {}", fileName, reportNumber);

            // ── Parse the REPORTING FOR line (line 2 of every block header) ──
            //
            // Layout of the first three header lines:
            //
            //  REPORT ID:  VSS-110          VISANET SETTLEMENT SERVICE     PAGE: 1
            //  REPORTING FOR: 1000557580 SUMM 423932   KENYA NET...        PROC DATE:  04MAR26
            //  ROLLUP TO:     9000337452 FAMILY BANK   SETTLEMENT SUMMARY  REPORT DATE: 04MAR26
            //  FUNDS XFER ENTITY: 9000337451 FAMILY BANK LIM
            //
            // Each line has two logical columns separated by large whitespace gaps.
            // We split on 2+ spaces and pick specific tokens.

            ReportHeader header = new ReportHeader();

            if (!iter.hasNext()) break;
            line = nextLine(iter);          // REPORTING FOR line
            if (line == null) continue;

            // REPORTING FOR value is the second large-whitespace token on this line;
            // PROC DATE is the last token.
            String[] reportingParts = line.split("\\s{2,}");
            reportName = reportingParts.length > 1 ? reportingParts[1].trim() : "-";
            header.reportingFor = reportName;   // same value — reportName IS reportingFor
            // Find PROC DATE on the same line
            for (int i = 0; i < reportingParts.length; i++) {
                if (reportingParts[i].contains("PROC DATE:")) {
                    // value may be attached ("PROC DATE:04MAR26") or next token
                    String raw = reportingParts[i].replace("PROC DATE:", "").trim();
                    header.procDate = raw.isEmpty() && i + 1 < reportingParts.length
                            ? reportingParts[i + 1].trim()
                            : raw;
                }
            }

            // ── ROLLUP TO line (line 3) ────────────────────────────────────
            if (!iter.hasNext()) break;
            String rollupLine = nextLine(iter);
            if (rollupLine != null) {
                String[] rollupParts = rollupLine.split("\\s{2,}");
                // Token 0: "ROLLUP TO:", token 1: the rollup entity value
                if (rollupParts.length > 1) header.rollupTo = rollupParts[1].trim();
                // Find REPORT DATE on the same line
                for (int i = 0; i < rollupParts.length; i++) {
                    if (rollupParts[i].contains("REPORT DATE:")) {
                        String raw = rollupParts[i].replace("REPORT DATE:", "").trim();
                        header.reportDate = raw.isEmpty() && i + 1 < rollupParts.length
                                ? rollupParts[i + 1].trim()
                                : raw;
                    }
                }
            }

            // ── FUNDS XFER ENTITY line (line 4) ───────────────────────────
            if (!iter.hasNext()) break;
            String fundsLine = nextLine(iter);
            if (fundsLine != null && fundsLine.contains("FUNDS XFER ENTITY:")) {
                String[] fundsParts = fundsLine.split("\\s{2,}");
                if (fundsParts.length > 1) header.fundsXferEntity = fundsParts[1].trim();
            } else {
                // Unexpected — push the line back so header scanning picks it up
                if (fundsLine != null) previousLine(iter);
            }

            clearingCurrency   = null;
            settlementCurrency = null;
            boolean foundTitling = false;

            // ── Scan remainder of header block for currencies + column titles ─
            while (iter.hasNext()) {
                line = nextLine(iter);
                if (line == null) continue;

                if (line.contains("REPORT ID:")) { previousLine(iter); break; }
                if (line.contains("*** END OF")) break;
                if (line.isBlank()) continue;

                // Extract currencies
                if (line.contains("SETTLEMENT CURRENCY:") || line.contains("CLEARING CURRENCY:")) {
                    String[] split = line.split(":");
                    String val = split[split.length - 1].trim();
                    if (line.contains("SETTLEMENT CURRENCY")) settlementCurrency = val;
                    else                                       clearingCurrency   = val;
                    continue;
                }

                // Column title row marks start of data
                if ((line.contains("ID") && line.contains("CREDITS") && line.contains("DEBITS"))
                        || (line.contains("COUNT") && line.contains("AMOUNT"))
                        || (line.contains("AMOUNT") && line.contains("FEE"))
                        || (line.contains("AMOUNT") && line.contains("ASSESSMENT")
                        && line.contains("FEE"))) {
                    foundTitling = true;
                    break;
                }
            }

            if (!foundTitling) {
                log.debug("[VssReportReader] [{}] No column titles found in {}", fileName, reportNumber);
                continue;
            }

            if (settlementCurrency == null) {
                log.warn("[VssReportReader] [{}] settlementCurrency is null for {} — skipping", fileName, reportNumber);
                continue;
            }

            // ── Dispatch to report-specific handler ───────────────────────
            if (reportNumber.contains("110")) {
                handleVss110(iter, reportNumber, reportName,
                        clearingCurrency, settlementCurrency,
                        fileName, moduleType, glMaintenance, header, results);

            } else if (reportNumber.contains("210")) {
                Settlements s = handleVss210(iter, reportNumber, reportName,
                        clearingCurrency, settlementCurrency,
                        fileName, moduleType, glMaintenance, header);
                if (s != null) results.add(s);

            } else if (reportNumber.contains("120")) {
                handleVss120(iter, reportNumber, reportName,
                        clearingCurrency, settlementCurrency,
                        fileName, moduleType, glMaintenance, header, results);
            }
        }

        log.info("[VssReportReader] [{}] Total records parsed: {}", fileName, results.size());
        return results;
    }

    // ── VSS-110: Settlement Summary ───────────────────────────────────────────

    /**
     * Reads all summary rows from a VSS-110 block until END OF or next REPORT ID.
     * Each data line has the format:  LABEL  [count]  credit  debit  total
     */
    private void handleVss110(ListIterator<String> iter,
                              String reportNumber, String reportName,
                              String clearingCurrency, String settlementCurrency,
                              String fileName, ModuleType moduleType, GlMaintenance glMaintenance,
                              ReportHeader header,
                              List<Settlements> results) {

        log.info("[VssReportReader] [{}] Handling VSS-110: {}", fileName, reportName);

        while (iter.hasNext()) {
            String line = nextLine(iter);
            if (line == null) continue;

            if (line.contains("REPORT ID:"))  { previousLine(iter); break; }
            if (line.contains("*** END OF"))  break;
            if (line.isBlank())               continue;

            String trimmed = line.trim();

            // Skip column headers / separators
            if (trimmed.startsWith("---") || trimmed.startsWith("COUNT")
                    || trimmed.startsWith("CREDIT") || trimmed.startsWith("DEBIT")
                    || trimmed.startsWith("AMOUNT") || trimmed.startsWith("PAGE")
                    || trimmed.startsWith("ROLLUP") || trimmed.startsWith("FUNDS XFER")
                    || trimmed.startsWith("REPORT DATE")) continue;

            // Try: label + count + credit + debit + total
            Matcher cm = COUNT_THREE_AMOUNT_PATTERN.matcher(trimmed);
            if (cm.matches()) {
                String label  = cm.group(1).trim();
                Long   count  = parseLong(cm.group(2));
                String credit = cm.group(3);
                String debit  = cm.group(4);
                String total  = cm.group(5);
                if (!label.isEmpty()) {
                    results.add(buildAmountRow(fileName, reportNumber, reportName,
                            label, credit, debit, total,
                            settlementCurrency, clearingCurrency, count,
                            moduleType, glMaintenance, header));
                }
                continue;
            }

            // Try: label + credit + debit + total (no count)
            Matcher tm = THREE_AMOUNT_PATTERN.matcher(trimmed);
            if (tm.matches()) {
                String label  = tm.group(1).trim();
                String credit = tm.group(2);
                String debit  = tm.group(3);
                String total  = tm.group(4);
                if (!label.isEmpty()) {
                    results.add(buildAmountRow(fileName, reportNumber, reportName,
                            label, credit, debit, total,
                            settlementCurrency, clearingCurrency, null,
                            moduleType, glMaintenance, header));
                }
            }
        }
    }

    // ── VSS-210: Currency Conversion Fees ─────────────────────────────────────

    /**
     * Reads a VSS-210 block and returns a single aggregated {@link Settlements}
     * representing the net settlement interchange amount.
     *
     * Line format: LABEL  settlInterchg  settlConvFee  clrInterchg  clrConvFee  issFxCalc
     */
    private Settlements handleVss210(ListIterator<String> iter,
                                     String reportNumber, String reportName,
                                     String clearingCurrency, String settlementCurrency,
                                     String fileName, ModuleType moduleType, GlMaintenance glMaintenance,
                                     ReportHeader header) {

        log.info("[VssReportReader] [{}] Handling VSS-210: {}", fileName, reportName);

        BigDecimal totalSettlAmt = BigDecimal.ZERO;
        String     partTranType  = "CR";
        String     lastLabel     = reportName;

        while (iter.hasNext()) {
            String line = nextLine(iter);
            if (line == null) continue;

            if (line.contains("REPORT ID:"))  { previousLine(iter); break; }
            if (line.contains("*** END OF"))  break;
            if (line.isBlank())               continue;

            String trimmed = line.trim();
            if (trimmed.startsWith("---") || trimmed.startsWith("COUNT")
                    || trimmed.startsWith("CREDIT") || trimmed.startsWith("DEBIT")
                    || trimmed.startsWith("AMOUNT") || trimmed.startsWith("PAGE")) continue;

            Matcher m = VSS210_PATTERN.matcher(trimmed);
            if (m.matches()) {
                String label = m.group(1).trim();
                String a1    = m.group(2); // settlement interchange

                BigDecimal amt = parseAmount(a1);
                totalSettlAmt  = totalSettlAmt.add(amt);
                partTranType   = a1.endsWith("DB") ? "DR" : "CR";
                if (!label.isEmpty()) lastLabel = label;
            }
        }

        if (totalSettlAmt.compareTo(BigDecimal.ZERO) == 0) return null;

        String particular = reportNumber + " | " + reportName + " | " + lastLabel
                + " | " + totalSettlAmt;
        return buildSettlement(fileName, reportNumber, lastLabel,
                totalSettlAmt, partTranType,
                settlementCurrency != null ? settlementCurrency
                        : (clearingCurrency != null ? clearingCurrency : "USD"),
                particular, null, moduleType, glMaintenance, header);
    }

    // ── VSS-120: BIN-level Transaction Detail ─────────────────────────────────

    /**
     * Reads VSS-120 transaction rows. Each row belongs to a subcategory (key) read
     * from the preceding non-indented line.
     */
    private void handleVss120(ListIterator<String> iter,
                              String reportNumber, String reportName,
                              String clearingCurrency, String settlementCurrency,
                              String fileName, ModuleType moduleType, GlMaintenance glMaintenance,
                              ReportHeader header,
                              List<Settlements> results) {

        log.info("[VssReportReader] [{}] Handling VSS-120: {}", fileName, reportName);

        while (iter.hasNext()) {
            String line = nextLine(iter);
            if (line == null) continue;

            if (line.contains("REPORT ID:"))  { previousLine(iter); break; }
            if (line.contains("*** END OF"))  break;
            if (line.isBlank())               continue;

            if (!line.startsWith("  ")) continue;

            String[] tokens = line.trim().split("\\s{2,}");
            String key = "";

            boolean lastTwoAreAmounts = tokens.length > 3
                    && AMOUNT_PATTERN.matcher(tokens[tokens.length - 1].trim()).find()
                    && AMOUNT_PATTERN.matcher(tokens[tokens.length - 2].trim()).find();

            if (!lastTwoAreAmounts) {
                key  = tokens[0].trim();
                if (!iter.hasNext()) break;
                line = nextLine(iter);
            } else {
                line = previousLine(iter);
                line = previousLine(iter);
                tokens = line.trim().split("\\s{2,}");
                key    = tokens[0].trim();
                line   = nextLine(iter);
                line   = nextLine(iter);
            }

            while (iter.hasNext()) {
                if (line == null) { line = nextLine(iter); continue; }

                if (line.contains("REPORT ID:")) { previousLine(iter); break; }
                if (line.contains("*** END OF")) break;

                if (!line.startsWith("   ")
                        || (!line.trim().isEmpty()
                        && !line.replaceAll("^\\s{1,3}", "").startsWith(" ")
                        && !key.isEmpty())) {
                    break;
                }

                createVss120Transaction(line, reportNumber, reportName, key,
                        clearingCurrency, settlementCurrency,
                        fileName, moduleType, glMaintenance, header, results);

                line = nextLine(iter);
            }
        }
    }

    /**
     * Parse one VSS-120 transaction line and add to results if amounts are valid.
     */
    private void createVss120Transaction(String line,
                                         String reportNumber, String reportName, String key,
                                         String clearingCurrency, String settlementCurrency,
                                         String fileName, ModuleType moduleType, GlMaintenance glMaintenance,
                                         ReportHeader header,
                                         List<Settlements> results) {
        String trimmed = line.trim();
        if (trimmed.isEmpty()) return;

        Matcher m = VSS120_AMT_PATTERN.matcher(trimmed);
        if (!m.find()) return;

        String creditRaw = m.group(1);
        String debitRaw  = m.group(2);

        BigDecimal credit = parseAmount(creditRaw);
        BigDecimal debit  = parseAmount(debitRaw);

        String label = trimmed.substring(0, m.start()).trim();
        if (label.isEmpty()) label = key;

        boolean isDebit = debitRaw.endsWith("DB");
        BigDecimal net  = isDebit ? debit.subtract(credit) : credit.subtract(debit);

        String particular = reportNumber + " | " + reportName + " | " + key + " | " + label
                + " | " + creditRaw + " / " + debitRaw;

        results.add(buildSettlement(fileName, reportNumber, label.isEmpty() ? key : label,
                net, isDebit ? "DR" : "CR",
                settlementCurrency != null ? settlementCurrency
                        : (clearingCurrency != null ? clearingCurrency : "KES"),
                particular, null, moduleType, glMaintenance, header));
    }

    // ── Builders ──────────────────────────────────────────────────────────────

    private Settlements buildAmountRow(String fileName, String reportNumber, String reportName,
                                       String label, String credit, String debit, String total,
                                       String settlCurr, String clearCurr, Long count,
                                       ModuleType moduleType, GlMaintenance glMaintenance,
                                       ReportHeader header) {
        BigDecimal cr     = parseAmount(credit);
        BigDecimal dr     = parseAmount(debit);
        boolean isDebit   = total.endsWith("DB");
        BigDecimal net    = isDebit ? dr.subtract(cr) : cr.subtract(dr);
        String particular = reportNumber + " | " + reportName + " | " + label + " | " + total;
        return buildSettlement(fileName, reportNumber, label, net,
                isDebit ? "DR" : "CR",
                settlCurr != null ? settlCurr : (clearCurr != null ? clearCurr : "KES"),
                particular, count, moduleType, glMaintenance, header);
    }

    /**
     * Central builder — maps each ReportHeader field to its own dedicated column
     * in {@link Settlements}.
     */
    private Settlements buildSettlement(String fileName, String reportNumber, String label,
                                        BigDecimal amount, String partTranType, String currency,
                                        String particular, Long count,
                                        ModuleType moduleType, GlMaintenance glMaintenance,
                                        ReportHeader header) {
        return Settlements.builder()
                .fileName(fileName)
                .transactionType(reportNumber)
                .referenceNumber(label)
                .settlementAmount(amount)
                .partTranType(partTranType)
                .currency(currency)
                .transParticular(particular)
                .terminalNumber(fileName)
                .transactionCount(count)
                .moduleType(moduleType)
                .glMaintenance(glMaintenance)
                .reportingFor(header.reportingFor)
                .rollupTo(header.rollupTo)
                .fundsXferEntity(header.fundsXferEntity)
                .procDate(header.procDate)
                .reportDate(header.reportDate)
                .settlementDate(parseProcDate(header.procDate))
                .build();
    }

    // ── Iterator helpers ──────────────────────────────────────────────────────

    private String nextLine(ListIterator<String> iter) {
        return iter.hasNext() ? iter.next() : null;
    }

    private String previousLine(ListIterator<String> iter) {
        return iter.hasPrevious() ? iter.previous() : null;
    }

    // ── Date parsing ──────────────────────────────────────────────────────────

    /** Parse VSS date strings like "04MAR26" → {@link Date}. Returns null on failure. */
    private Date parseProcDate(String raw) {
        if (raw == null || raw.isBlank() || raw.equals("-")) return null;
        try {
            return new SimpleDateFormat("ddMMMyy", Locale.ENGLISH).parse(raw.trim());
        } catch (Exception e) {
            log.warn("[VssReportReader] Cannot parse procDate '{}': {}", raw, e.getMessage());
            return null;
        }
    }

    // ── Amount parsing ────────────────────────────────────────────────────────

    public static BigDecimal parseAmount(String raw) {
        if (raw == null || raw.trim().isEmpty()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(raw.trim()
                    .replace(",", "")
                    .replace("DB", "")
                    .replace("CR", ""));
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static Long parseLong(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            return Long.parseLong(raw.trim().replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}