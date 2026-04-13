package co.ke.emtechhousee.emtr.Utils;

public class CodeUtils {

    /**
     * Normalizes a PIC or legacy code by ensuring it is at least 4 digits long
     * by padding with leading zeros if it is numeric.
     * If the input is '70', it becomes '0070'.
     * If the input is '401', it becomes '0401'.
     * If it's already '0070' or longer, it's left as is (if numeric).
     *
     * @param code the code to normalize
     * @return the normalized code
     */
    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return code;
        }
        String trimmed = code.trim();
        // Check if it's purely numeric
        if (trimmed.matches("\\d+")) {
            return String.format("%04d", Integer.parseInt(trimmed));
        }
        return trimmed;
    }

    /**
     * Strips leading zeros from a numeric string.
     * If the input is '0070', it becomes '70'.
     * If the input is '0401', it becomes '401'.
     *
     * @param code the code to strip
     * @return the code without leading zeros
     */
    public static String stripLeadingZeros(String code) {
        if (code == null || code.isBlank()) {
            return code;
        }
        String trimmed = code.trim();
        if (trimmed.matches("\\d+")) {
            // Parse and format back as a string to remove leading zeros
            return String.valueOf(Long.parseLong(trimmed));
        }
        return trimmed;
    }
}
