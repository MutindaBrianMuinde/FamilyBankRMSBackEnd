package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;


import lombok.Getter;
import java.util.List;

public class CachedPreview {
    @Getter
    private final List<Object> headers;
    @Getter
    private final List<List<Object>> rows;
    private final long expiresAtMillis;

    public CachedPreview(List<Object> headers, List<List<Object>> rows, long expiresAtMillis) {
        this.headers = headers;
        this.rows = rows;
        this.expiresAtMillis = expiresAtMillis;
    }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAtMillis;
    }
}

