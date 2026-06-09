package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;

import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileTypeReaderUtils {

    public List<String[]> readCsvWithCharset(File file, Charset charset) throws IOException, CsvException {
        try (CSVReader csvReader = new CSVReader(
                new InputStreamReader(new FileInputStream(file), charset))) {
            List<String[]> rows = csvReader.readAll();
            for (String[] row : rows) {
                for (int i = 0; i < row.length; i++) {
                    row[i] = normalizeScientificNotation(row[i]);
                }
            }
            return rows;
        }
    }

    /**
     * Detects if a cell value is in scientific/exponential notation (e.g. "2.60518E+14")
     * and converts it to a plain numeric string (e.g. "260518000000000").
     * 
     * Values with non-numeric characters around 'E' (e.g. alphanumeric references like
     * "5216D52250AB0319E063752BA2A94FFC") are NOT touched — BigDecimal parsing will fail
     * for those and we return the original value.
     * 
     * This is safe because the scientific notation was introduced by Excel's export;
     * the underlying numeric value within double precision (~15 significant digits) is
     * faithfully recovered.
     */
    private String normalizeScientificNotation(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        // Fast check: only attempt if the value contains 'E' or 'e' (scientific notation marker)
        if (!value.contains("E") && !value.contains("e")) {
            return value;
        }
        try {
            java.math.BigDecimal bd = new java.math.BigDecimal(value.trim());
            String plain = bd.toPlainString();

            if (plain.endsWith(".0")) {
                plain = plain.substring(0, plain.length() - 2);
            } else if (plain.contains(".")) {
                // Remove trailing zeros after decimal point
                plain = bd.stripTrailingZeros().toPlainString();
            }
            return plain;
        } catch (NumberFormatException e) {
            return value;
        }
    }

    public List<String> convertToStringLines(List<String[]> rows, String delimiter) {
        return rows.stream()
                .map(row -> convertRowToString(row, delimiter))
                .collect(Collectors.toList());
    }

    private String convertRowToString(String[] row, String delimiter) {
        return String.join(delimiter, row);
    }

    public int evaluateDataQuality(List<String> lines) {
        if (lines == null || lines.isEmpty()) return 0;

        int score = 100;
        int mojibakeCount = 0;

        for (String line : lines) {
            if (line == null) continue;

            // Detect common mojibake patterns
            if (containsMojibake(line)) {
                mojibakeCount++;
            }

            // Reward lines with normal financial text
            if (line.matches(".*[A-Za-z0-9\\s,.-].*")) {
                score += 2;
            }
        }

        // Heavy penalty if too many corrupted lines
        if (mojibakeCount > lines.size() * 0.3) {
            score -= 60;
        }

        return Math.max(0, score);
    }

    private boolean containsMojibake(String text) {
        return text.contains("Ã") || text.contains("Â") || text.contains("â") ||
               text.contains("Ã©") || text.contains("Ã¨") || text.contains("Ã¼") ||
               text.contains("Ã¤") || text.contains("Ã¶") ||
               text.matches(".*[\\uFFFD\\u0080-\\u009F].*");
    }

}
