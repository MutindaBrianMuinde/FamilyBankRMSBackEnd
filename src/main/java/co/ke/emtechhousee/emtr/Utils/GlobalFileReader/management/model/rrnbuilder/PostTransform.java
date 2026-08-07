package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Represents a single post-extraction transform step applied to the value
 * produced by a REGEX rule after the capture group is extracted.
 *
 * Steps are applied in order. Supported types:
 * <ul>
 *   <li><b>replace</b> – replace occurrences of {@code from} with {@code to}.
 *       Set {@code useRegex=true} to treat {@code from} as a regex pattern.</li>
 *   <li><b>split</b> – split on {@code delimiter} and keep the part at {@code index}
 *       (0-based; negative values count from the end, e.g. -1 = last part).</li>
 *   <li><b>trim</b> – strip leading/trailing whitespace.</li>
 *   <li><b>uppercase</b> – convert to upper case.</li>
 *   <li><b>lowercase</b> – convert to lower case.</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PostTransform {

    /** Transform type: replace | split | trim | uppercase | lowercase */
    private String type;

    // ── replace ──────────────────────────────────────────────────────────────
    /** String or regex to find (for "replace"). */
    private String from;
    /** Replacement string (for "replace"). Defaults to "" when null. */
    private String to;
    /** Whether {@code from} is a regex pattern (for "replace"). */
    private Boolean useRegex;

    // ── split ────────────────────────────────────────────────────────────────
    /** Delimiter to split on (for "split"). */
    private String delimiter;
    /**
     * 0-based index of the part to keep after splitting (for "split").
     * Negative values count from the end: -1 = last part.
     */
    private Integer index;
}
