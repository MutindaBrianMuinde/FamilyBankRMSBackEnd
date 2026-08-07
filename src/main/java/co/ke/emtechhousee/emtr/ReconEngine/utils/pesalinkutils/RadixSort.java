package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Component
public class RadixSort {

    private static final int  RADIX              = 256;
    private static final int  NUMERIC_PAD_WIDTH  = 39;
    private static final int  DATETIME_PAD_WIDTH = 19;
    private static final char NULL_CHAR           = '\uFFFF';

    private static final List<DateTimeFormatter> DT_FORMATTERS = List.of(
            DateTimeFormatter.ISO_INSTANT,
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSSSSS"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy"),
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss"),
            DateTimeFormatter.ofPattern("yyyyMMdd")
    );

    public void sort(List<Transactions> records) {
        if (records == null || records.isEmpty()) return;
        int n = records.size();

        String[] keys = new String[n];
        int maxLen = 0;
        for (int i = 0; i < n; i++) {
            keys[i] = toSortKey(records.get(i).getSerialNumber());
            if (keys[i].length() > maxLen) maxLen = keys[i].length();
        }


        Transactions[] src    = records.toArray(new Transactions[0]);
        Transactions[] dst    = new Transactions[n];
        String[]       keySrc = keys;
        String[]       keyDst = new String[n];

        int[] count = new int[RADIX + 1];

        for (int pos = maxLen - 1; pos >= 0; pos--) {
            Arrays.fill(count, 0);


            for (String k : keySrc) {
                count[charAt(k, pos) + 1]++;
            }


            for (int r = 0; r < RADIX; r++) {
                count[r + 1] += count[r];
            }


            for (int i = 0; i < n; i++) {
                int bucket    = charAt(keySrc[i], pos);
                int pos2      = count[bucket]++;
                dst[pos2]    = src[i];
                keyDst[pos2] = keySrc[i];
            }


            Transactions[] tmpT = src;    src    = dst;    dst    = tmpT;
            String[]       tmpS = keySrc; keySrc = keyDst; keyDst = tmpS;
        }

        try {
            for (int i = 0; i < n; i++) {
                records.set(i, src[i]);
            }
        } catch (UnsupportedOperationException e) {
            log.warn("RadixSort: records list is immutable, sorting cannot be applied in-place. Consider providing a mutable list.");
            throw e;
        }
    }


    private int charAt(String key, int pos) {
        return pos < key.length() ? key.charAt(pos) : 0;
    }

    private String toSortKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return String.valueOf(NULL_CHAR).repeat(NUMERIC_PAD_WIDTH);
        }

        String s = raw.trim();


        try {
            BigInteger bi = new BigInteger(s.replace("_", ""));
            if (bi.signum() < 0) {
                return "0" + String.format("%0" + (NUMERIC_PAD_WIDTH - 1) + "d", bi.abs());
            }
            return String.format("%0" + NUMERIC_PAD_WIDTH + "d", bi);
        } catch (NumberFormatException ignored) {}

        Instant instant = parseInstant(s);
        if (instant != null) {
            long epochNano = toEpochNano(instant);
            return String.format("%0" + DATETIME_PAD_WIDTH + "d", epochNano);
        }

        return s;
    }

    private Instant parseInstant(String s) {
        if (s.matches("^\\d{19}$")) {
            try {
                long nanos = Long.parseLong(s);
                return Instant.ofEpochSecond(nanos / 1_000_000_000L, nanos % 1_000_000_000L);
            } catch (Exception ignored) {}
        }
        if (s.matches("^\\d{13}$")) {
            try { return Instant.ofEpochMilli(Long.parseLong(s)); }
            catch (Exception ignored) {}
        }
        if (s.matches("^\\d{10}$")) {
            try { return Instant.ofEpochSecond(Long.parseLong(s)); }
            catch (Exception ignored) {}
        }

        for (DateTimeFormatter fmt : DT_FORMATTERS) {
            try { return fmt.parse(s, Instant::from); }
            catch (Exception ignored) {}
            try { return LocalDateTime.parse(s, fmt).atZone(ZoneId.systemDefault()).toInstant(); }
            catch (Exception ignored) {}
            try { return LocalDate.parse(s, fmt).atStartOfDay(ZoneId.systemDefault()).toInstant(); }
            catch (Exception ignored) {}
        }

        return null;
    }

    private long toEpochNano(Instant instant) {
        try {
            return Math.addExact(
                    Math.multiplyExact(instant.getEpochSecond(), 1_000_000_000L),
                    instant.getNano()
            );
        } catch (ArithmeticException e) {
            return instant.getEpochSecond() > 0 ? Long.MAX_VALUE : Long.MIN_VALUE;
        }
    }
}