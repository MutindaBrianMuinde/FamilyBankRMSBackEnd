package co.ke.emtechhousee.emtr.ReconEngine.HelperClasses;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;

@Component
public class ReconHelperMethods {

    private final SimpleDateFormat TIME_STAMP_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    private final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");
    @PersistenceContext
    private EntityManager entityManager;

    public static String buildLockKey(Long glId, String processingDate) {
        return glId + "_" + processingDate;
    }

    public String now() { return TIME_STAMP_FORMAT.format(new Date()); }

    public boolean isAmountColumn(String columnName) {
        if (columnName == null) return false;

        String lowerColumn = columnName.toLowerCase();
        return lowerColumn.contains("amount") ||
                lowerColumn.startsWith("columna") ||
                lowerColumn.startsWith("columnb") ||
                lowerColumn.startsWith("columnc") ||
                lowerColumn.startsWith("columnd") ||
                lowerColumn.startsWith("columne");
    }

    public Date parseProcessingDate(String dateStr) throws InvalidDateFormatException, ParseException {
        DATE_FORMAT.setLenient(false);
        Date date = DATE_FORMAT.parse(dateStr);
        if (!DATE_FORMAT.format(date).equals(dateStr)) throw new InvalidDateFormatException();
        return date;
    }

    public Date safeParseDate(Object value) {
        if (value == null) return null;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);

        if (value instanceof Date date) return date;

        if (value instanceof String str) {
            try {
                return sdf.parse(str.trim());
            } catch (ParseException ignored) {
                return null;
            }
        }

        if (value instanceof Long epoch) return new Date(epoch);

        return null;
    }


    public String safeString(Object o) { return o == null ? "" : String.valueOf(o).trim(); }

    public BigDecimal safeBigDecimal(Object o) {
        if (o == null) return BigDecimal.ZERO;
        if (o instanceof BigDecimal bd) return bd;
        if (o instanceof Number n) return new BigDecimal(n.toString());
        if (o instanceof String s) {
            try { return new BigDecimal(s.replace(",", "").trim()); } catch (Exception ignored) {}
        }
        return BigDecimal.ZERO;
    }

    public Object parseValue(String raw, Class<?> type) {

        try {
            if (type == String.class) return raw;

            if (type == BigDecimal.class) return new BigDecimal(raw);

            if (type == Long.class) return Long.valueOf(raw);

            if (type == Integer.class) return Integer.valueOf(raw);

            if (type == Boolean.class) {
                return raw.equalsIgnoreCase("true") ||
                        raw.equalsIgnoreCase("yes")  ||
                        raw.equalsIgnoreCase("1");
            }

            if (type == Date.class) {
                LocalDate ld = LocalDate.parse(raw);
                return java.sql.Date.valueOf(ld);
            }

            if (type == LocalDateTime.class) {
                return LocalDateTime.parse(raw.replace(" ", "T"));
            }

            return null;

        } catch (Exception ex) {
            return null;
        }
    }

    public List<FileConfig> loadFileConfigs(Long glId) {
        return entityManager.createQuery("""
                SELECT fc FROM FileConfig fc
                WHERE fc.glMaintenance.id = :glId
                AND fc.status = true
                """, FileConfig.class)
                .setParameter("glId", glId)
                .getResultList();
    }



}
