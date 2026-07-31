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
 *   <li>{@code :glMaintenanceId} — the GL Maintenance ID from Step 1 configuration</li>
 *   <li>{@code :sourceType}      — SOURCE or DESTINATION</li>
 *   <li>{@code :reconDate}       — the reconciliation date after applying {@code reconDateOffset} days</li>
 *   <li>{@code :glAccount}       — (legacy) the GL account number</li>
 * </ul>
 * <p>
 * When a parameter is not present in the SQL, it is silently ignored by NamedParameterJdbcTemplate.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseQueryService {

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;

    /**
     * Execute a balance SQL query with support for multiple parameter types.
     *
     * @param query             SQL query with named parameters
     * @param glMaintenanceId   GL Maintenance ID from Step 1 — used for :glMaintenanceId
     * @param sourceType        SOURCE or DESTINATION — used for :sourceType
     * @param glAccount         GL account number (legacy) — used for :glAccount
     * @param reconDate         Base reconciliation date
     * @param reconDateOffset   Days to add to reconDate (negative = look back)
     * @return Scalar balance value from the first column of the first row, or null if no rows
     */
    public BigDecimal executeBalanceQuery(String query,
                                          Long glMaintenanceId,
                                          String sourceType,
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
            
            // New parameters: glMaintenanceId and sourceType
            if (glMaintenanceId != null) {
                params.addValue("glMaintenanceId", glMaintenanceId);
            }
            if (StringUtils.hasText(sourceType)) {
                params.addValue("sourceType", sourceType);
            }
            
            // Legacy parameter: glAccount
            if (StringUtils.hasText(glAccount)) {
                params.addValue("glAccount", glAccount);
            }
            
            // Date parameter
            if (effectiveDate != null) {
                params.addValue("reconDate", effectiveDate);
            }

            log.info("Executing balance query | glMaintenanceId={} | sourceType={} | glAccount={} | effectiveDate={} (base={}, offset={}) | SQL={}",
                    glMaintenanceId, sourceType, glAccount, effectiveDate, reconDate, reconDateOffset,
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

    /**
     * Legacy overload for backward compatibility.
     * @deprecated Use the new overload with glMaintenanceId and sourceType parameters.
     */
    @Deprecated
    public BigDecimal executeBalanceQuery(String query,
                                          String glAccount,
                                          LocalDate reconDate,
                                          int reconDateOffset) {
        return executeBalanceQuery(query, null, null, glAccount, reconDate, reconDateOffset);
    }
}
