package co.ke.emtechhousee.emtr.FloatRecon.reader;

import co.ke.emtechhousee.emtr.FloatRecon.dto.CoreFileRow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Reads the core balance CSV files and extracts per-branch float and super-agency balances.
 * 
 * NEW STRUCTURE (2024):
 * Two separate CSV files are provided:
 *   - A01040003_DDMMYYYY.csv – Branch Float Account balances
 *   - A01040007_DDMMYYYY.csv – Super Agency Float Account balances
 * 
 * CSV Format (both files):
 *   "GL_CODE","GL_DESC","GL_CATEGORY","CATEGORY","FIN_YEAR","BRANCH_CODE","CCY_CODE",
 *   "FCY_OPENING_AMOUNT","FCY_CLOSING_AMOUNT","LCY_OPENING_AMOUNT","LCY_CLOSING_AMOUNT",
 *   "CLOSING_DATE","OPENING_DATE"
 * 
 * Key columns:
 *   - GL_CODE: A01040003 (float) or A01040007 (super agency)
 *   - BRANCH_CODE: 3-digit branch code (e.g., "001", "028", "000")
 *   - LCY_CLOSING_AMOUNT: The balance to use for reconciliation
 * 
 * The reader:
 *   1. Reads both float and super-agency CSV files
 *   2. Extracts branch codes and closing balances
 *   3. Merges results into CoreFileRow objects (one per branch code)
 */
@Slf4j
@Component
public class FloatCoreFileReader {

    // ── GL codes ───────────────────────────────────────────────────────────
    private static final String FLOAT_GL_CODE        = "A01040003";
    private static final String SUPER_AGENCY_GL_CODE = "A01040007";

    /**
     * Reads one or more CSV files (float and/or super-agency) and returns a flat list of CoreFileRows,
     * one per branch code (merged from both file types).
     * 
     * @param files List of CSV files to read (can include both A01040003 and A01040007 files)
     * @return List of CoreFileRow objects with branch codes and balances
     */
    public List<CoreFileRow> read(List<File> files) {

        // Maps to collect balances by branch code
        Map<Integer, BigDecimal> floatBalances = new LinkedHashMap<>();
        Map<Integer, BigDecimal> superAgencyBalances = new LinkedHashMap<>();

        for (File file : files) {
            log.info("[FloatCoreReader] Processing: {}", file.getAbsolutePath());
            try {
                String ext = extension(file.getName());
                if (ext.equals("csv")) {
                    readCsv(file, floatBalances, superAgencyBalances);
                } else {
                    log.warn("[FloatCoreReader] Unsupported file type '{}' – skipping. Expected CSV.", file.getName());
                }
            } catch (Exception e) {
                log.error("[FloatCoreReader] Failed to read '{}': {}", file.getName(), e.getMessage(), e);
                throw new RuntimeException("Failed to read core float CSV file: " + file.getName(), e);
            }
        }

        // Merge into CoreFileRow list (one per branch code)
        List<CoreFileRow> result = buildRows(floatBalances, superAgencyBalances);

        log.info("[FloatCoreReader] Total branch rows extracted: {} (float entries: {}, SA entries: {})", 
                result.size(), floatBalances.size(), superAgencyBalances.size());
        return result;
    }

    // ── CSV reading ────────────────────────────────────────────────────────

    private void readCsv(File file, 
                         Map<Integer, BigDecimal> floatBalances,
                         Map<Integer, BigDecimal> superAgencyBalances) throws IOException {

        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {

            String headerLine = br.readLine();
            if (headerLine == null) {
                log.warn("[FloatCoreReader] Empty file: {}", file.getName());
                return;
            }

            // Build header index map
            List<String> headers = parseLine(headerLine);
            Map<String, Integer> idx = new HashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                idx.put(headers.get(i).trim().toUpperCase().replace("\"", ""), i);
            }
            log.debug("[FloatCoreReader] Headers found: {}", headers);

            // Validate required columns exist
            if (!idx.containsKey("GL_CODE") || !idx.containsKey("BRANCH_CODE") || !idx.containsKey("LCY_CLOSING_AMOUNT")) {
                log.error("[FloatCoreReader] Missing required columns. Found: {}", idx.keySet());
                throw new RuntimeException("CSV missing required columns: GL_CODE, BRANCH_CODE, LCY_CLOSING_AMOUNT");
            }

            String line;
            int lineNo = 1;
            int floatCount = 0;
            int saCount = 0;

            while ((line = br.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;

                List<String> cols = parseLine(line);

                String glCode = col(cols, idx, "GL_CODE");
                String branchCodeStr = col(cols, idx, "BRANCH_CODE");
                BigDecimal closingAmount = dec(cols, idx, "LCY_CLOSING_AMOUNT");

                if (glCode == null || branchCodeStr == null) {
                    log.debug("[FloatCoreReader] Skipping line {} - missing GL_CODE or BRANCH_CODE", lineNo);
                    continue;
                }

                // Parse branch code (remove leading zeros, convert to integer)
                Integer branchCode;
                try {
                    branchCode = Integer.parseInt(branchCodeStr.trim());
                } catch (NumberFormatException e) {
                    log.warn("[FloatCoreReader] Invalid branch code '{}' at line {} - skipping", branchCodeStr, lineNo);
                    continue;
                }

                glCode = glCode.trim().toUpperCase();

                if (FLOAT_GL_CODE.equals(glCode)) {
                    floatBalances.put(branchCode, closingAmount);
                    floatCount++;
                    log.debug("[FloatCoreReader] Float: branchCode={} balance={}", branchCode, closingAmount);
                } else if (SUPER_AGENCY_GL_CODE.equals(glCode)) {
                    superAgencyBalances.put(branchCode, closingAmount);
                    saCount++;
                    log.debug("[FloatCoreReader] SuperAgency: branchCode={} balance={}", branchCode, closingAmount);
                }
            }

            log.info("[FloatCoreReader] File '{}' processed: {} lines, {} float entries, {} SA entries",
                    file.getName(), lineNo, floatCount, saCount);
        }
    }

    /** Builds one CoreFileRow per branch code (union of branch codes from both maps). */
    private List<CoreFileRow> buildRows(Map<Integer, BigDecimal> floatMap,
                                        Map<Integer, BigDecimal> superMap) {
        
        // Get all unique branch codes from both maps
        Set<Integer> allBranchCodes = new TreeSet<>();
        allBranchCodes.addAll(floatMap.keySet());
        allBranchCodes.addAll(superMap.keySet());

        List<CoreFileRow> rows = new ArrayList<>();

        for (Integer branchCode : allBranchCodes) {
            BigDecimal floatBal = floatMap.getOrDefault(branchCode, BigDecimal.ZERO);
            BigDecimal superBal = superMap.getOrDefault(branchCode, BigDecimal.ZERO);

            // Skip if both balances are zero
            if (floatBal.compareTo(BigDecimal.ZERO) == 0 
                    && superBal.compareTo(BigDecimal.ZERO) == 0) {
                log.debug("[FloatCoreReader] Skipping branchCode={} - both balances are zero", branchCode);
                continue;
            }

            CoreFileRow row = CoreFileRow.builder()
                    .branchCode(branchCode)
                    .branchName(null) // Will be resolved from BranchConfig later
                    .floatGlCode(FLOAT_GL_CODE)
                    .floatBalance(floatBal)
                    .superAgencyGlCode(SUPER_AGENCY_GL_CODE)
                    .superAgencyBalance(superBal)
                    .build();

            log.debug("[FloatCoreReader] BranchCode={} float={} superAgency={}",
                    branchCode, floatBal, superBal);
            rows.add(row);
        }

        return rows;
    }

    // ── Simple quoted-CSV line parser ─────────────────────────────────────

    /**
     * Splits a CSV line respecting double-quoted fields (which may contain commas).
     */
    private List<String> parseLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                // Handle escaped double-quote ""
                if (inQuotes && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    sb.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                fields.add(sb.toString().trim());
                sb.setLength(0);
            } else {
                sb.append(c);
            }
        }
        fields.add(sb.toString().trim());
        return fields;
    }

    // ── Helpers ───────────────────────────────────────────────────────────

    private String col(List<String> cols, Map<String, Integer> idx, String name) {
        Integer i = idx.get(name.toUpperCase());
        if (i == null || i >= cols.size()) return null;
        String v = cols.get(i);
        // Remove surrounding quotes if present
        if (v != null) {
            v = v.replace("\"", "").trim();
        }
        return (v == null || v.isBlank()) ? null : v;
    }

    private BigDecimal dec(List<String> cols, Map<String, Integer> idx, String name) {
        String v = col(cols, idx, name);
        if (v == null) return BigDecimal.ZERO;
        try { 
            return new BigDecimal(v.replace(",", "").trim()); 
        } catch (NumberFormatException e) { 
            return BigDecimal.ZERO; 
        }
    }

    private String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1).toLowerCase() : "";
    }
}