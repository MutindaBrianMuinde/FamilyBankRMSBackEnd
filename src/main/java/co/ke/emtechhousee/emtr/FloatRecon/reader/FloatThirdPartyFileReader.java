package co.ke.emtechhousee.emtr.FloatRecon.reader;

import co.ke.emtechhousee.emtr.FloatRecon.dto.ThirdPartyFileRow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Reads the M-Pesa statement CSV and, for each distinct STORE_SHORT_CODE
 * where ACCOUNT_TYPE_NAME = "Float Account", returns only the LAST transaction
 * (ordered by START_TIMESTAMP ascending).
 *
 * Expected CSV columns (comma-delimited, first row = header):
 *   START_TIMESTAMP, ACCOUNT_TYPE_NAME, RECEIPT_NUMBER, END_TIMESTAMP,
 *   TRANSACTION_PARTY_DETAILS, CREDIT_AMOUNT, DEBIT_AMOUNT, BALANCE, STORE_SHORT_CODE
 *
 * Uses plain BufferedReader with a simple quoted-field parser to handle
 * embedded commas in TRANSACTION_PARTY_DETAILS.
 */
@Slf4j
@Component
public class FloatThirdPartyFileReader {

    private static final String FLOAT_ACCOUNT_TYPE = "Float Account";

    public List<ThirdPartyFileRow> read(List<File> files) {

        List<ThirdPartyFileRow> result = new ArrayList<>();

        for (File file : files) {
            log.info("[FloatTPReader] Processing: {}", file.getAbsolutePath());
            try {
                result.addAll(readCsv(file));
            } catch (Exception e) {
                log.error("[FloatTPReader] Failed to read '{}': {}", file.getName(), e.getMessage(), e);
                throw new RuntimeException("Failed to read M-Pesa float file: " + file.getName(), e);
            }
        }

        log.info("[FloatTPReader] Total last-transaction rows returned: {}", result.size());
        return result;
    }

    // ── CSV reading ────────────────────────────────────────────────────────

    private List<ThirdPartyFileRow> readCsv(File file) throws IOException {

        // store code → list of float-account rows for that store
        Map<String, List<RawRow>> byStore = new LinkedHashMap<>();

        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {

            String headerLine = br.readLine();
            if (headerLine == null) {
                log.warn("[FloatTPReader] Empty file: {}", file.getName());
                return Collections.emptyList();
            }

            // Build header index map
            List<String> headers = parseLine(headerLine);
            Map<String, Integer> idx = new HashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                idx.put(headers.get(i).trim().toUpperCase(), i);
            }
            log.info("[FloatTPReader] Headers found: {}", headers);

            String line;
            int lineNo = 1;
            while ((line = br.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) continue;

                List<String> cols = parseLine(line);

                String accountType = col(cols, idx, "ACCOUNT_TYPE_NAME");
                if (!FLOAT_ACCOUNT_TYPE.equals(accountType)) continue;

                String storeCode = col(cols, idx, "STORE_SHORT_CODE");
                if (storeCode == null || storeCode.isBlank()) continue;
                // Strip leading zeros so "032164" is treated the same as "32164"
                storeCode = storeCode.replaceFirst("^0+(?!$)", "");

                RawRow row = new RawRow(
                        col(cols, idx, "START_TIMESTAMP"),
                        accountType,
                        col(cols, idx, "RECEIPT_NUMBER"),
                        col(cols, idx, "END_TIMESTAMP"),
                        col(cols, idx, "TRANSACTION_PARTY_DETAILS"),
                        dec(cols, idx, "CREDIT_AMOUNT"),
                        dec(cols, idx, "DEBIT_AMOUNT"),
                        dec(cols, idx, "BALANCE")
                );

                byStore.computeIfAbsent(storeCode, k -> new ArrayList<>()).add(row);
            }
            log.info("[FloatTPReader] Processed {} lines, distinct Float Account stores: {}", lineNo, byStore.size());
        }

        // For each store: sort by START_TIMESTAMP asc, take the last row
        List<ThirdPartyFileRow> result = new ArrayList<>();

        for (Map.Entry<String, List<RawRow>> entry : byStore.entrySet()) {
            String       storeCode = entry.getKey();
            List<RawRow> rows      = entry.getValue();

            rows.sort(Comparator.comparing(r -> r.startTimestamp != null ? r.startTimestamp : ""));
            RawRow last = rows.get(rows.size() - 1);

            ThirdPartyFileRow out = ThirdPartyFileRow.builder()
                    .storeShortCode(storeCode)
                    .startTimestamp(last.startTimestamp)
                    .accountTypeName(last.accountTypeName)
                    .receiptNumber(last.receiptNumber)
                    .endTimestamp(last.endTimestamp)
                    .transactionPartyDetails(last.transactionPartyDetails)
                    .creditAmount(last.creditAmount)
                    .debitAmount(last.debitAmount)
                    .balance(last.balance)
                    .build();

            log.debug("[FloatTPReader] Store={} lastTx={} receipt={} balance={}",
                    storeCode, last.startTimestamp, last.receiptNumber, last.balance);
            result.add(out);
        }

        return result;
    }

    // ── Simple quoted-CSV line parser ─────────────────────────────────────

    /**
     * Splits a CSV line respecting double-quoted fields (which may contain commas).
     */
    private List<String> parseLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder sb    = new StringBuilder();
        boolean inQuotes    = false;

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
        return (v == null || v.isBlank()) ? null : v;
    }

    private BigDecimal dec(List<String> cols, Map<String, Integer> idx, String name) {
        String v = col(cols, idx, name);
        if (v == null) return BigDecimal.ZERO;
        try { return new BigDecimal(v.replace(",", "").trim()); }
        catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }

    // ── Internal record ───────────────────────────────────────────────────

    private record RawRow(
            String     startTimestamp,
            String     accountTypeName,
            String     receiptNumber,
            String     endTimestamp,
            String     transactionPartyDetails,
            BigDecimal creditAmount,
            BigDecimal debitAmount,
            BigDecimal balance
    ) {}
}

