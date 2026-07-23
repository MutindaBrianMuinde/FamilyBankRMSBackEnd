package co.ke.emtechhousee.emtr.Settlements.visa.readers;

import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.FileReader;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VcbVssReader
 * ─────────────────────────────────────────────────────────────────────────────
 * Reads ONE VCB (Victoria Commercial Bank) VSS file and produces exactly
 * 6 settlement records per day.
 *
 * WHY ONE FILE
 * ────────────
 * Unlike Family Bank's own settlement which arrives as two files (EVNG/USD and
 * MNG/KES), VCB settlement data is embedded in a single shared VSS file
 * (e.g. Vic_01_04_2026.TXT).  That file contains both KES domestic blocks and
 * USD international blocks for the VCB sub-entities.
 *
 * VCB ENTITY HIERARCHY (within Family Bank's settlement)
 * ──────────────────────────────────────────────────────
 *   Family Bank root (9000337451 USD / 9000337452 KES)
 *     └── SUMM 45474004  (9000732194 USD / 9000732199 KES) ← VCB primary rollup
 *     └── SUMM 49506605  (9000818442 USD / 9000818445 KES) ← Victoria Commer rollup
 *           └── VICTORIA COMMER (9000818440 USD / 9000818443 KES)
 *
 * THE 6 RECORDS PRODUCED (tag=VCB, fileName=VSS_VCB)
 * ────────────────────────────────────────────────────
 *   #  Reference Number                           CCY  Dir   Source Block
 *   1  REIMBURSEMENT FEES TOTAL ISSUER USD        USD  CR    SUMM 45474004 USD
 *   2  NET SETTLEMENT AMOUNT SUMM 45474004 USD    USD  DR    SUMM 45474004 USD
 *   3  REIMBURSEMENT FEES TOTAL ISSUER KES        KES  CR    SUMM 45474004 KES
 *   4  NET SETTLEMENT AMOUNT SUMM 45474004        KES  DR    SUMM 45474004 KES
 *   5  NET SETTLEMENT AMOUNT SUMM 49506605        KES  DR    SUMM 49506605 KES
 *   6  NET SETTLEMENT AMOUNT SUMM 49506605 USD    USD  DR    SUMM 49506605 USD
 *
 * Currency suffixes in reference numbers disambiguate entries of the same type
 * that appear in both currencies (REIMB FEES, NET SETTLEMENT SUMM 45474004,
 * and NET SETTLEMENT SUMM 49506605).
 *
 * PROC DATE FILTERING
 * ───────────────────
 * The VCB file contains historical rollup blocks (no PROC DATE) alongside
 * today's settlement blocks.  The reader only processes blocks whose PROC DATE
 * matches the settlement date passed in the request, skipping all others.
 *
 * MATCHING SCHEMA (in VisaSettlementProcessor.VCB_SCHEMA)
 * ────────────────────────────────────────────────────────
 *   new SchemaEntry("VSS-110","REIMBURSEMENT FEES TOTAL ISSUER USD",     EXACT,"CR","USD")
 *   new SchemaEntry("VSS-110","NET SETTLEMENT AMOUNT SUMM 45474004 USD", EXACT,"DR","USD")
 *   new SchemaEntry("VSS-110","REIMBURSEMENT FEES TOTAL ISSUER KES",     EXACT,"CR","KES")
 *   new SchemaEntry("VSS-110","NET SETTLEMENT AMOUNT SUMM 45474004",     EXACT,"DR","KES")
 *   new SchemaEntry("VSS-110","NET SETTLEMENT AMOUNT SUMM 49506605",     EXACT,"DR","KES")
 *   new SchemaEntry("VSS-110","NET SETTLEMENT AMOUNT SUMM 49506605 USD", EXACT,"DR","USD")
 */
@Component
@Slf4j
public class VcbVssReader {

    // ── VCB entity IDs ───────────────────────────────────────────────────────

    /** SUMM 45474004 — VCB primary rollup (both currencies) */
    private static final Set<String> SUMM_45474004 = Set.of("9000732194", "9000732199");

    /** SUMM 49506605 — Victoria Commercial Bank rollup (both currencies) */
    private static final Set<String> SUMM_49506605 = Set.of("9000818442", "9000818445");

    // ── Patterns ─────────────────────────────────────────────────────────────

    private static final Pattern AMT_RE  = Pattern.compile("(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)");
    private static final Pattern PROC_RE = Pattern.compile("PROC DATE:\\s+(\\S+)");

    /** Section headers that delimit blocks of data in VSS-110 */
    private static final Set<String> SECTIONS = Set.of(
            "INTERCHANGE VALUE", "REIMBURSEMENT FEES", "VISA CHARGES", "TOTAL");

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Read the single VCB file and return up to 6 settlement records.
     *
     * @param path          full path to the VCB .TXT file
     * @param fileName      logical name — must be "VSS_VCB"
     * @param settlementDate yyyy-MM-dd string used to filter blocks by PROC DATE
     * @param mt            active ModuleType
     * @param gl            GL maintenance
     * @return list of up to 6 {@link Settlements} (before schema enforcement)
     */
    public List<Settlements> read(String path, String fileName,
                                  String settlementDate,
                                  ModuleType mt, GlMaintenance gl) {

        // Convert yyyy-MM-dd → ddMMMyy format used in the file (e.g. "01APR26")
        String targetProcDate = toVssDate(settlementDate);

        log.info("[VcbVssReader] file='{}' tag={} targetProcDate={}",
                path, fileName, targetProcDate);

        List<String> lines = readLines(path);
        if (lines.isEmpty()) {
            log.warn("[VcbVssReader] Empty or unreadable: {}", path);
            return Collections.emptyList();
        }

        List<Settlements> result = new ArrayList<>();

        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);

            // Only VSS-110 report blocks
            if (!l.contains("REPORT ID:") || !l.contains("VSS-110")) continue;

            // ── Parse block header ────────────────────────────────────────
            String rf = "-", rt = "-", sc = "-", procDate = "-", rptDate = "-";
            for (int j = i; j < Math.min(i + 12, lines.size()); j++) {
                String ll = lines.get(j);
                if (j > i && ll.contains("REPORT ID:")) break;
                if (rf.equals("-") && ll.contains("REPORTING FOR:"))
                    rf = segment(ll, "REPORTING FOR:");
                if (rt.equals("-") && ll.contains("ROLLUP TO:"))
                    rt = segment(ll, "ROLLUP TO:");
                if (sc.equals("-") && ll.contains("SETTLEMENT CURRENCY:"))
                    sc = after(ll, "SETTLEMENT CURRENCY:").trim();
                Matcher pm = PROC_RE.matcher(ll);
                if (pm.find() && procDate.equals("-")) procDate = pm.group(1).trim();
            }

            String rfId  = firstToken(rf);
            boolean is45 = SUMM_45474004.contains(rfId);
            boolean is49 = SUMM_49506605.contains(rfId);

            // Only VCB entities
            if (!is45 && !is49) continue;

            // ── PROC DATE FILTER — skip historical rollup blocks ──────────
            if (!procDate.equals(targetProcDate)) {
                log.debug("[VcbVssReader] Skipping L{} rfId={} procDate='{}' (want '{}')",
                        i + 1, rfId, procDate, targetProcDate);
                continue;
            }

            boolean isKes = "KES".equalsIgnoreCase(sc);
            boolean isUsd = "USD".equalsIgnoreCase(sc);
            Date    sDate = parseVssDate(procDate);

            log.info("[VcbVssReader] Processing L{}: rfId={} ccy={} procDate={}",
                    i + 1, rfId, sc, procDate);

            // ── Scan block body ───────────────────────────────────────────
            String sec = null;

            for (int j = i + 1; j < Math.min(i + 150, lines.size()); j++) {
                String line = lines.get(j);
                String t    = line.trim();

                if (t.contains("*** END OF VSS-110")) break;
                if (t.contains("REPORT ID:")  && j > i + 1) break;
                if (t.isEmpty()) continue;

                // Section marker
                if (SECTIONS.contains(t)) { sec = t; continue; }

                // Skip sub-total aggregation lines
                if (t.startsWith("TOTAL INTERCHANGE VALUE")
                        || t.startsWith("TOTAL REIMBURSEMENT FEES")
                        || t.startsWith("TOTAL VISA CHARGES")) continue;

                if (sec == null) continue;

                // Last amount on the line = TOTAL column
                List<String> amts = allAmts(line);
                if (amts.isEmpty()) continue;
                String lastRaw = amts.get(amts.size() - 1);
                BigDecimal amt = parseAmt(lastRaw);
                if (amt.compareTo(BigDecimal.ZERO) == 0) continue;

                String dir   = lastRaw.endsWith("DB") ? "DR" : "CR";
                String label = t.replaceAll("\\s{3,}.*", "").trim().toUpperCase();

                switch (sec) {

                    case "REIMBURSEMENT FEES":
                        // Only from SUMM 45474004 (primary VCB entity)
                        if (is45 && "TOTAL ISSUER".equals(label)) {
                            // Suffix the currency to make the reference unique
                            String refNo = "REIMBURSEMENT FEES TOTAL ISSUER " + sc;
                            result.add(build("VSS-110", refNo, amt, dir, sc,
                                    fileName, rf, rt, procDate, rptDate, sDate, mt, gl));
                            log.info("[VcbVssReader]   #{} {} {} {}", result.size(), refNo, amt, dir);
                        }
                        break;

                    case "TOTAL":
                        if ("NET SETTLEMENT AMOUNT".equals(label)) {
                            // Build a unique reference number:
                            //   SUMM 45474004 USD → "NET SETTLEMENT AMOUNT SUMM 45474004 USD"
                            //   SUMM 45474004 KES → "NET SETTLEMENT AMOUNT SUMM 45474004"
                            //   SUMM 49506605 KES → "NET SETTLEMENT AMOUNT SUMM 49506605"
                            //   SUMM 49506605 USD → "NET SETTLEMENT AMOUNT SUMM 49506605 USD"
                            String refNo;
                            if      (is45 && isUsd) refNo = "NET SETTLEMENT AMOUNT SUMM 45474004 USD";
                            else if (is45 && isKes) refNo = "NET SETTLEMENT AMOUNT SUMM 45474004";
                            else if (is49 && isUsd) refNo = "NET SETTLEMENT AMOUNT SUMM 49506605 USD";
                            else                    refNo = "NET SETTLEMENT AMOUNT SUMM 49506605";

                            result.add(build("VSS-110", refNo, amt, dir, sc,
                                    fileName, rf, rt, procDate, rptDate, sDate, mt, gl));
                            log.info("[VcbVssReader]   #{} {} {} {}", result.size(), refNo, amt, dir);
                        }
                        break;
                }
            }
        }

        log.info("[VcbVssReader] Produced {} record(s) from '{}'", result.size(), path);
        if (result.size() != 6) {
            log.warn("[VcbVssReader] Expected 6 records, got {}. Check PROC DATE filter " +
                    "(target='{}') and VCB entity IDs.", result.size(), targetProcDate);
        }
        return result;
    }

    // ── Builder ───────────────────────────────────────────────────────────────

    private Settlements build(String rep, String refNo,
                              BigDecimal amt, String dir, String ccy,
                              String fileName, String rf, String rt,
                              String procDate, String rptDate, Date settleDate,
                              ModuleType mt, GlMaintenance gl) {
        return Settlements.builder()
                .transactionType(rep)
                .referenceNumber(refNo)
                .settlementAmount(amt)
                .partTranType(dir)
                .currency(ccy)
                .transParticular(rep + " | " + refNo + " | "
                        + amt.toPlainString() + (dir.equals("DR") ? "DB" : "CR"))
                .fileName(fileName)
                .terminalNumber(fileName)
                .reportingFor(rf)
                .rollupTo(rt)
                .fundsXferEntity(rt)          // VCB entities roll up to Family Bank root
                .procDate(procDate)
                .reportDate(rptDate)
                .settlementDate(settleDate)
                .moduleType(mt)
                .glMaintenance(gl)
                .build();
    }

    // ── Utilities ─────────────────────────────────────────────────────────────

    /** Extract the primary segment after a key, up to first triple-space gap */
    private String segment(String line, String key) {
        String tail = after(line, key).trim();
        return tail.split("\\s{3,}")[0].trim();
    }

    private String after(String line, String key) {
        int idx = line.indexOf(key);
        return idx >= 0 ? line.substring(idx + key.length()) : "";
    }

    private String firstToken(String s) {
        if (s == null || s.isBlank()) return "-";
        return s.trim().split("\\s+")[0];
    }

    private List<String> allAmts(String line) {
        List<String> list = new ArrayList<>();
        Matcher m = AMT_RE.matcher(line);
        while (m.find()) list.add(m.group(1));
        return list;
    }

    private BigDecimal parseAmt(String raw) {
        if (raw == null) return BigDecimal.ZERO;
        try {
            return new BigDecimal(
                    raw.replace(",", "").replace("CR", "").replace("DB", "").trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    /**
     * Convert yyyy-MM-dd to the ddMMMyy format used in VSS PROC DATE fields.
     * e.g. "2026-04-01" → "01APR26"
     */
    private String toVssDate(String yyyyMmDd) {
        if (yyyyMmDd == null || yyyyMmDd.length() < 10) return "-";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(yyyyMmDd);
            return new SimpleDateFormat("ddMMMyy", Locale.ENGLISH).format(d).toUpperCase();
        } catch (Exception e) {
            log.warn("[VcbVssReader] Cannot convert date '{}': {}", yyyyMmDd, e.getMessage());
            return "-";
        }
    }

    private Date parseVssDate(String vssDate) {
        if (vssDate == null || vssDate.isBlank() || "-".equals(vssDate)) return null;
        try {
            return new SimpleDateFormat("ddMMMyy", Locale.ENGLISH).parse(vssDate);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> readLines(String path) {
        List<String> lines = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(
                new FileReader(path, Charset.forName("ISO-8859-1")))) {
            String line;
            while ((line = br.readLine()) != null)
                lines.add(line.replace("\r", "").replace("\f", ""));
        } catch (Exception e) {
            log.error("[VcbVssReader] Cannot read '{}': {}", path, e.getMessage());
        }
        return lines;
    }
}
