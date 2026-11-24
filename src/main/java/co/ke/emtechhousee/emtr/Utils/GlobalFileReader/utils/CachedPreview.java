package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;


import lombok.Getter;
import java.util.List;

public class CachedPreview {
    @Getter
    private final List<Object> headers;
    @Getter
    private final List<List<Object>> rows;
    @Getter
    private final List<String> rawFileLines;  // Raw file lines for balance extraction
    @Getter
    private final AiReadQualitySummary quality;  // Null when the file was not read by the AI path
    private final long expiresAtMillis;

    public CachedPreview(List<Object> headers, List<List<Object>> rows, long expiresAtMillis) {
        this(headers, rows, null, null, expiresAtMillis);
    }

    public CachedPreview(List<Object> headers, List<List<Object>> rows, List<String> rawFileLines, long expiresAtMillis) {
        this(headers, rows, rawFileLines, null, expiresAtMillis);
    }

    public CachedPreview(List<Object> headers, List<List<Object>> rows, List<String> rawFileLines,
                         AiReadQualitySummary quality, long expiresAtMillis) {
        this.headers = headers;
        this.rows = rows;
        this.rawFileLines = rawFileLines;
        this.quality = quality;
        this.expiresAtMillis = expiresAtMillis;
    }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAtMillis;
    }
}

