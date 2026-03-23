package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Service for executing parameterised SQL queries for DATABASE_QUERY balance extraction.
 * <p>
 * Supported named parameters in the SQL:
 * <ul>
 *   <li>{@code :glAccount}  — the GL account number resolved from the GlMaintenance record</li>
 *   <li>{@code :reconDate}  — the reconciliation date after applying {@code reconDateOffset} days</li>
 * </ul>
 * <p>
 * When neither parameter is present in the SQL (e.g. the query already has literal values
 * for a preview call) the query is executed as-is; {@code NamedParameterJdbcTemplate}
 * silently ignores parameters that are not referenced in the SQL.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseQueryService {

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    /**
     * Execute a balance SQL query, binding {@code :glAccount} and {@code :reconDate} when present.
     *
     * @param query          SQL query (may contain {@code :glAccount} / {@code :reconDate}, or may be fully literal)
     * @param glAccount      GL account number — may be {@code null} for preview calls with fully-literal SQL
     * @param reconDate      Base reconciliation date — may be {@code null} for preview calls
     * @param reconDateOffset Days to add to {@code reconDate} before binding (negative = look back)
     * @return Scalar balance value from the first column of the first row, or {@code null} if no rows
     */
    public BigDecimal executeBalanceQuery(String query,
                                          String glAccount,
                                          LocalDate reconDate,
                                          int reconDateOffset) {
        if (!StringUtils.hasText(query)) {
            log.warn("executeBalanceQuery called with blank query");
            return null;
        }

        try {
            // Resolve the effective recon date (apply offset when reconDate is provided)
            LocalDate effectiveDate = reconDate != null ? reconDate.plusDays(reconDateOffset) : null;

            // Build parameter source — NamedParameterJdbcTemplate ignores params not in the SQL
            MapSqlParameterSource params = new MapSqlParameterSource();
            if (StringUtils.hasText(glAccount)) {
                params.addValue("glAccount", glAccount);
            }
            if (effectiveDate != null) {
                params.addValue("reconDate", effectiveDate);
            }

            log.info("Executing balance query | glAccount={} | effectiveDate={} (base={}, offset={}) | SQL={}",
                    glAccount, effectiveDate, reconDate, reconDateOffset,
                    query.length() > 120 ? query.substring(0, 120) + "..." : query);

            List<Map<String, Object>> results = namedParameterJdbcTemplate.queryForList(query, params);

            if (results == null || results.isEmpty()) {
                log.warn("Balance query returned no rows");
                return null;
            }
            if (results.size() > 1) {
                log.warn("Balance query returned {} rows — using first row", results.size());
            }

            // Return first column of first row as BigDecimal
            Object value = results.get(0).values().iterator().next();
            if (value == null) {
                log.warn("Balance query returned NULL value");
                return null;
            }

            if (value instanceof BigDecimal bd) return bd;
            if (value instanceof Number n)  return BigDecimal.valueOf(n.doubleValue());
            return new BigDecimal(value.toString());

        } catch (Exception e) {
            log.error("Error executing balance query: {}", e.getMessage(), e);
            throw new FileReaderException("Database query execution failed: " + e.getMessage());
        }
    }
}
