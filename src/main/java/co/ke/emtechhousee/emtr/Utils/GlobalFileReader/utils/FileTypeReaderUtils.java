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
            return csvReader.readAll();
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
