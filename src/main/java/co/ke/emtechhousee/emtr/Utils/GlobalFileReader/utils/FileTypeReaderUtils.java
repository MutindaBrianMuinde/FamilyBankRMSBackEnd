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
                    row[i] = sanitizeCell(row[i]);
                    row[i] = normalizeScientificNotation(row[i]);
                }
            }
            return rows;
        }
    }

    private String sanitizeCell(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        return value
                .replace('\u00A0', ' ')              // Non-breaking space → regular space
                .replace("\uFFFD", "")               // Replacement character
                .replace("\uFEFF", "")               // BOM / zero-width no-break space
                .replaceAll("[\\u200B-\\u200D]", "") // Zero-width spaces/joiners
                .replaceAll("[\\u0080-\\u009F]", "") // C1 control characters
                .replaceAll("\\p{Cntrl}", "");       // Any remaining control characters
    }

    private String normalizeScientificNotation(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        // Only match strict Excel scientific notation format: digits.digitsE+digits or digits.digitsE-digits
        // e.g. "2.60518E+14", "1.5E-3", "-3.14E+02"
        // Does NOT match: "805035884e10", "8050745001sx8eo", "5216D52250AB0319E063752BA2A94FFC"
        if (!value.matches("-?\\d+\\.\\d+[Ee][+\\-]\\d+")) {
            return value;
        }
        try {
            java.math.BigDecimal bd = new java.math.BigDecimal(value.trim());
            String plain = bd.toPlainString();

            if (plain.endsWith(".0")) {
                plain = plain.substring(0, plain.length() - 2);
            } else if (plain.contains(".")) {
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
        int replacementCharCount = 0;

        for (String line : lines) {
            if (line == null) continue;

            // Count replacement characters (strongest indicator of wrong charset)
            long replacements = line.chars().filter(c -> c == '\uFFFD').count();
            replacementCharCount += (int) replacements;

            // Detect common mojibake patterns
            if (containsMojibake(line)) {
                mojibakeCount++;
            }

            // Reward lines with normal financial text
            if (line.matches(".*[A-Za-z0-9\\s,.-].*")) {
                score += 2;
            }
        }

        // Heavy penalty for replacement characters — each one means a byte couldn't be decoded
        score -= replacementCharCount * 10;

        // Heavy penalty if too many corrupted lines
        if (mojibakeCount > lines.size() * 0.3) {
            score -= 60;
        }

        return Math.max(0, score);
    }

    private boolean containsMojibake(String text) {
        return text.contains("\uFFFD") ||
               text.contains("Ã") || text.contains("Â") || text.contains("â") ||
               text.contains("Ã©") || text.contains("Ã¨") || text.contains("Ã¼") ||
               text.contains("Ã¤") || text.contains("Ã¶") ||
               text.matches(".*[\\u0080-\\u009F].*");
    }

}
