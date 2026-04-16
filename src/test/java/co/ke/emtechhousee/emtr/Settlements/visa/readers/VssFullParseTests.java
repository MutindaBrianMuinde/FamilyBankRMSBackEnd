package co.ke.emtechhousee.emtr.Settlements.visa.readers;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Full parse trace for both VSS.txt (KES/MNG) and VSS1.txt (USD/EVNG).
 * Outputs every record with section, label and amount so we can compare
 * against the expected values visible in the screenshots.
 */
class VssFullParseTests {

    // ── same patterns as VssReportReader ───────────────────────────────────────

    private static final Pattern VSS110_LINE_RE = Pattern.compile(
            "^(.*?)\\s{3,}(?:(\\d[\\d,]*)\\s+)?\\d[\\d,]*\\.\\d{2}(?:CR|DB)?\\s+\\d[\\d,]*\\.\\d{2}(?:CR|DB)?\\s+(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)\\s*$"
    );
    private static final Pattern FEE_SUMMARY_RE = Pattern.compile(
            "^((?:TOTAL|NET)\\s+(?:ACQUIRER|ISSUER)\\s+(?:REIMB FEES|CHARGES))\\b"
    );
    private static final Pattern AMT_RE = Pattern.compile("(\\d[\\d,]*\\.\\d{2}(?:CR|DB)?)");
    private static final Pattern REPORT_ID_RE = Pattern.compile("REPORT ID:\\s+(VSS-[\\w-]+)");
    private static final Pattern RF_RE = Pattern.compile("REPORTING FOR:\\s+(\\d+)");
    private static final Pattern RT_RE = Pattern.compile("ROLLUP TO:\\s+(\\d+)");
    private static final Pattern FUNDS_XFER_RE = Pattern.compile("FUNDS TRANSFER AMOUNT:\\s+([\\d,]+\\.\\d{2}(?:CR|DB)?)");

    private static final Set<String> VSS110_SECTIONS = new LinkedHashSet<>(Arrays.asList(
            "INTERCHANGE VALUE", "REIMBURSEMENT FEES", "VISA CHARGES", "TOTAL"
    ));

    // ── helpers ────────────────────────────────────────────────────────────────

    record ParsedRecord(String reportType, String label, String rawAmount, String currency) {}

    private String extractReportId(String line) {
        Matcher m = REPORT_ID_RE.matcher(line);
        return m.find() ? m.group(1).trim() : null;
    }

    private boolean isEndOfBlock(String line) {
        return line.contains("*** END OF") || line.contains("*** NO DATA");
    }

    private boolean startsNewBlock(String line) {
        return line.contains("REPORT ID:");
    }

    // ── full trace of one file ─────────────────────────────────────────────────

    private void traceFile(String label, String resourcePath, String rootEntityId) throws IOException {
        Path path = Paths.get(resourcePath);
        if (!Files.exists(path)) {
            System.out.println("[" + label + "] FILE NOT FOUND: " + path.toAbsolutePath());
            return;
        }

        List<String> lines = Files.readAllLines(path);
        ListIterator<String> it = lines.listIterator();

        System.out.println("\n");
        System.out.println("╔══════════════════════════════════════════════════════════════════════╗");
        System.out.println("║  " + label + " — " + path.getFileName() + "  (" + lines.size() + " lines)");
        System.out.println("╠══════════════════════════════════════════════════════════════════════╣");

        List<ParsedRecord> evngRecords = new ArrayList<>();

        while (it.hasNext()) {
            String line = it.next();
            if (!line.contains("REPORT ID:")) continue;

            String reportNum = extractReportId(line);
            if (reportNum == null) continue;

            boolean is110 = reportNum.contains("110");
            boolean is130 = reportNum.contains("130");
            boolean is140 = reportNum.contains("140");
            boolean is210 = reportNum.contains("210");

            if (!is110 && !is130 && !is140 && !is210) {
                skipToEnd(it); continue;
            }

            // Read header
            String rfLine = it.hasNext() ? it.next() : "";
            String rtLine = it.hasNext() ? it.next() : "";

            Matcher rfm = RF_RE.matcher(rfLine);
            Matcher rtm = RT_RE.matcher(rtLine);
            String rfId = rfm.find() ? rfm.group(1) : "?";
            String rtId = rtm.find() ? rtm.group(1) : "?";

            if (!rfId.equals(rtId) || !rfId.equals(rootEntityId)) {
                skipToEnd(it); continue;
            }

            System.out.println("║");
            System.out.println("║  ┌─ " + reportNum + "  REPORTING FOR: " + rfId + "  (ROOT ENTITY)");

            // consume rest of header
            String settlCurrency = "?";
            String fundsXferAmt = null;
            while (it.hasNext()) {
                String h = it.next();
                if (startsNewBlock(h)) { it.previous(); break; }
                if (isEndOfBlock(h)) { it.previous(); break; }
                if (h.contains("SETTLEMENT CURRENCY:")) {
                    settlCurrency = h.substring(h.indexOf("SETTLEMENT CURRENCY:") + 20).trim();
                }
                Matcher fm = FUNDS_XFER_RE.matcher(h.trim());
                if (fm.find()) fundsXferAmt = fm.group(1);
                if ((h.contains("COUNT") && h.contains("AMOUNT"))
                        || (h.contains("CREDITS") && h.contains("DEBITS"))
                        || (h.contains("INTERCHANGE") && h.contains("FEE"))) break;
            }

            if (fundsXferAmt != null) {
                System.out.printf("║  │  %-55s = %s%n", reportNum + " | FUNDS TRANSFER AMOUNT", fundsXferAmt);
                evngRecords.add(new ParsedRecord(reportNum, "FUNDS TRANSFER AMOUNT", fundsXferAmt, settlCurrency));
            }

            if (is110) {
                parse110(it, reportNum, settlCurrency, evngRecords);
            } else if (is130 || is140) {
                parse130_140(it, reportNum, settlCurrency, evngRecords);
            } else {
                parse210(it, reportNum, settlCurrency, evngRecords);
            }
        }

        System.out.println("║");
        System.out.println("╠══════════════════════════════════════════════════════════════════════╣");
        System.out.println("║  TOTAL RECORDS EXTRACTED: " + evngRecords.size());
        System.out.println("╠══════════════════════════════════════════════════════════════════════╣");
        System.out.printf("║  %-3s  %-12s  %-45s  %s%n", "#", "REPORT", "LABEL", "AMOUNT");
        System.out.println("║  ───  ────────────  ─────────────────────────────────────────────  ──────────────────");
        for (int i = 0; i < evngRecords.size(); i++) {
            ParsedRecord r = evngRecords.get(i);
            System.out.printf("║  %-3d  %-12s  %-45s  %s  [%s]%n",
                    i + 1, r.reportType(), r.label(), r.rawAmount(), r.currency());
        }
        System.out.println("╚══════════════════════════════════════════════════════════════════════╝");
    }

    private void parse110(ListIterator<String> it, String reportNum, String currency,
                          List<ParsedRecord> out) {
        String currentSection = null;
        boolean netDone = false;

        while (it.hasNext()) {
            String line = it.next();
            if (startsNewBlock(line)) { it.previous(); break; }
            if (isEndOfBlock(line)) break;
            if (netDone) continue;

            String t = line.trim();
            if (t.isEmpty()) continue;

            if (t.startsWith("---") || t.startsWith("COUNT") || t.startsWith("CREDIT")
                    || t.startsWith("DEBIT") || t.startsWith("AMOUNT") || t.startsWith("PAGE")
                    || t.startsWith("ROLLUP") || t.startsWith("FUNDS XFER") || t.startsWith("REPORT DATE")
                    || t.startsWith("REPORTING FOR") || t.startsWith("PROC DATE")
                    || t.startsWith("SETTLEMENT CURRENCY") || t.startsWith("CLEARING CURRENCY")
                    || t.startsWith("FUNDS TRANSFER AMOUNT") || t.startsWith("INTERCHANGE AMOUNT")
                    || t.startsWith("REIMBURSEMENT FEE") || t.startsWith("ACQUIRER TRANSACTIONS")
                    || t.startsWith("ISSUER TRANSACTIONS")) continue;

            if (VSS110_SECTIONS.contains(t)) {
                currentSection = t;
                System.out.printf("║  │  [section: %s]%n", t);
                continue;
            }

            if (t.startsWith("TOTAL OTHER") || t.startsWith("TOTAL INTERCHANGE VALUE")
                    || t.startsWith("TOTAL REIMBURSEMENT FEES") || t.startsWith("TOTAL VISA CHARGES")) continue;

            boolean isNetLine = t.startsWith("NET SETTLEMENT AMOUNT");
            if (currentSection == null && !isNetLine) continue;

            Matcher m = VSS110_LINE_RE.matcher(t);
            if (!m.matches()) continue;

            String rawLabel = m.group(1).trim();
            String total = m.group(3).trim();
            if (rawLabel.isEmpty()) continue;

            String label;
            if (isNetLine) label = rawLabel;
            else if ("TOTAL".equals(currentSection)) label = rawLabel;
            else label = currentSection + " " + rawLabel;

            System.out.printf("║  │  %-55s = %s%n", reportNum + " | " + label, total);
            out.add(new ParsedRecord(reportNum, label, total, currency));

            if (isNetLine) netDone = true;
        }
    }

    private void parse130_140(ListIterator<String> it, String reportNum, String currency,
                               List<ParsedRecord> out) {
        Map<String, String[]> staged = new LinkedHashMap<>();
        while (it.hasNext()) {
            String line = it.next();
            if (startsNewBlock(line)) { it.previous(); break; }
            if (isEndOfBlock(line)) break;

            String t = line.trim();
            if (t.isEmpty() || t.startsWith("---") || t.startsWith("PAGE")) continue;

            Matcher sm = FEE_SUMMARY_RE.matcher(t);
            if (!sm.find()) continue;

            String lbl = sm.group(1).trim();
            Matcher am = AMT_RE.matcher(t);
            List<String> amts = new ArrayList<>();
            while (am.find()) amts.add(am.group(1));
            if (amts.isEmpty()) continue;

            String rawAmt = amts.get(amts.size() - 1);
            String key = lbl.toUpperCase().replaceAll("^(TOTAL|NET)\\s+", "").replaceAll("\\s+", " ");
            staged.put(key, new String[]{rawAmt, lbl});
        }
        for (String[] v : staged.values()) {
            System.out.printf("║  │  %-55s = %s%n", reportNum + " | " + v[1], v[0]);
            out.add(new ParsedRecord(reportNum, v[1], v[0], currency));
        }
    }

    private void parse210(ListIterator<String> it, String reportNum, String currency,
                          List<ParsedRecord> out) {
        String clearCurr = currency;
        Map<String, String> staged = new LinkedHashMap<>();
        while (it.hasNext()) {
            String line = it.next();
            if (startsNewBlock(line)) { it.previous(); break; }
            if (isEndOfBlock(line)) break;
            String t = line.trim();
            if (t.startsWith("CLEARING CURRENCY:")) {
                String v = t.substring("CLEARING CURRENCY:".length()).trim();
                if (!v.isEmpty()) clearCurr = v;
            }
            if (!t.startsWith("TOTAL CURRENCY CONVERSION FEES")) continue;
            Matcher am = AMT_RE.matcher(t);
            if (am.find()) staged.put(clearCurr, am.group(1));
        }
        for (Map.Entry<String, String> e : staged.entrySet()) {
            System.out.printf("║  │  %-55s = %s  [%s]%n",
                    reportNum + " | TOTAL CURRENCY CONVERSION FEES", e.getValue(), e.getKey());
            out.add(new ParsedRecord(reportNum, "TOTAL CURRENCY CONVERSION FEES", e.getValue(), e.getKey()));
        }
    }

    private void skipToEnd(ListIterator<String> it) {
        while (it.hasNext()) {
            String l = it.next();
            if (isEndOfBlock(l)) break;
            if (startsNewBlock(l)) { it.previous(); break; }
        }
    }

    // ── tests ──────────────────────────────────────────────────────────────────

    @Test
    void traceVssMng() throws IOException {
        // VSS.txt = KES (Morning / MNG) — root entity 9000337452
        traceFile("VSS_MNG (KES)", "src/main/resources/VSS.txt", "9000337452");
    }

    @Test
    void traceVssEvng() throws IOException {
        // VSS1.txt = USD (Evening / EVNG) — root entity 9000337451
        traceFile("VSS_EVNG (USD)", "src/main/resources/VSS1.txt", "9000337451");
    }
}

