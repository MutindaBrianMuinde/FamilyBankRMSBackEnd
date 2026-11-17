package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dependency-free check that the assembled transaction rows agree with the printed running
 * balance. For each consecutive pair of rows the balance change must equal one of the amounts
 * printed on either of the two rows, in magnitude. Both rows are consulted because ascending
 * statements carry the movement on the lower row and descending (newest-first) statements carry
 * it on the upper one; magnitudes make either sign convention work (negative, bracketed, or a
 * separate debit/credit column). It only measures: the caller surfaces the breaks through the
 * read's needs-review flag.
 */
final class BalanceReconciliationValidator {

    /** Amounts are printed to two decimals; allow rounding noise between the chain steps. */
    private static final BigDecimal TOLERANCE = new BigDecimal("0.05");

    record Result(int checkedPairs, int breaks, String example) {}

    private BalanceReconciliationValidator() {}

    /**
     * {@code rows} hold one cell per configured column, in config order (the caller expands them
     * to printed column positions only after this check), so a spec's list position is its cell.
     */
    static Result validate(List<List<String>> rows, List<GfrAiReadService.ColumnSpec> cols) {
        int balanceCol = -1;
        for (int k = 0; k < cols.size(); k++) {
            String type = cols.get(k).type();
            if (type != null && type.toLowerCase(Locale.ROOT).contains("balance")) {
                balanceCol = k;
                break;
            }
        }
        if (balanceCol < 0 || rows.size() < 2) return new Result(0, 0, null);

        int checked = 0;
        int breaks = 0;
        String example = null;
        BigDecimal previous = cellAmount(rows.get(0), balanceCol);
        for (int i = 1; i < rows.size(); i++) {
            BigDecimal current = cellAmount(rows.get(i), balanceCol);
            if (previous == null || current == null) {
                previous = current;
                continue;
            }
            List<BigDecimal> movements = new ArrayList<>(movementsOf(rows.get(i), cols, balanceCol));
            movements.addAll(movementsOf(rows.get(i - 1), cols, balanceCol));
            BigDecimal delta = current.subtract(previous).abs();
            BigDecimal previousValue = previous;
            previous = current;
            if (movements.isEmpty()) continue;
            checked++;
            boolean reconciles = movements.stream()
                    .anyMatch(m -> m.abs().subtract(delta).abs().compareTo(TOLERANCE) <= 0);
            if (!reconciles) {
                breaks++;
                if (example == null) {
                    example = "rows " + i + "->" + (i + 1) + ": balance " + previousValue.toPlainString()
                            + " -> " + current.toPlainString() + " moved " + delta.toPlainString()
                            + ", nearby amounts " + movements.stream().map(BigDecimal::toPlainString).toList();
                }
            }
        }
        return new Result(checked, breaks, example);
    }

    private static List<BigDecimal> movementsOf(List<String> row, List<GfrAiReadService.ColumnSpec> cols,
                                                int balanceCol) {
        List<BigDecimal> amounts = new ArrayList<>();
        for (int k = 0; k < cols.size() && k < row.size(); k++) {
            if (k == balanceCol) continue;
            String type = cols.get(k).type();
            if (type == null) continue;
            String t = type.toLowerCase(Locale.ROOT);
            if (!t.contains("amount") && !t.contains("amt")) continue;
            BigDecimal amount = parse(row.get(k));
            if (amount != null) amounts.add(amount);
        }
        return amounts;
    }

    private static BigDecimal cellAmount(List<String> row, int index) {
        return index < row.size() ? parse(row.get(index)) : null;
    }

    /** Parses a printed amount: currency prefix, CR/DR suffix, thousands commas, brackets, sign. */
    static BigDecimal parse(String cell) {
        if (cell == null) return null;
        String s = cell.trim();
        if (s.isEmpty()) return null;
        boolean negative = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true;
            s = s.substring(1, s.length() - 1).trim();
        }
        s = s.replaceFirst("^[A-Za-z]{3}\\s+", "")
                .replaceFirst("\\s+(?i:CR|DR)$", "")
                .replace(",", "")
                .replace(" ", "")
                .replace("\u00A0", "");
        if (s.startsWith("-")) {
            negative = !negative;
            s = s.substring(1);
        } else if (s.startsWith("+")) {
            s = s.substring(1);
        }
        if (!s.matches("\\d+(?:\\.\\d+)?")) return null;
        BigDecimal value = new BigDecimal(s);
        return negative ? value.negate() : value;
    }
}
