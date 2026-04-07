package co.ke.emtechhousee.emtr.FloatRecon.util;

/**
 * Normalises branch names so that whitespace variations such as
 * "OL - KALOU" and "OL-KALOU", or "INDUSTRIAL  AREA" and "INDUSTRIAL AREA",
 * resolve to the same canonical string.
 *
 * Rules applied (in order):
 *  1. Trim leading/trailing whitespace.
 *  2. Collapse every run of whitespace to a single space.
 *  3. Remove spaces immediately before or after a hyphen
 *     (e.g. "OL - KALOU" → "OL-KALOU").
 *  4. Convert to UPPER CASE so case differences are also eliminated.
 */
public final class BranchNameNormaliser {

    private BranchNameNormaliser() {}

    /**
     * Returns the normalised form of {@code name}, or {@code null} if the
     * input is {@code null}.  A blank input is returned as an empty string.
     */
    public static String normalise(String name) {
        if (name == null) return null;
        String s = name.trim();
        // Collapse internal whitespace runs → single space
        s = s.replaceAll("\\s+", " ");
        // Remove spaces around hyphens: "OL - KALOU" → "OL-KALOU"
        s = s.replaceAll("\\s*-\\s*", "-");
        // Upper-case for canonical comparison
        return s.toUpperCase();
    }
}

