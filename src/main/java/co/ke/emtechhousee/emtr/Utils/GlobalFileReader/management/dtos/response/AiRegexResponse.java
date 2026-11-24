package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiRegexResponse {
    private String regex;
    private String model;
    private boolean ok;
    private String notice;
    private List<Match> matches;
    /** "AI" when the model wrote the pattern, "LOCAL" when it was built from the samples in code. */
    private String source;
    /** True when the model could not produce a verified pattern and the local builder can still be run. */
    private boolean localAvailable;
    /**
     * One entry per row layout. A single layout produces one pattern; samples from different
     * layouts produce one pattern per layout, each verified against the samples it covers.
     */
    private List<PatternSuggestion> patterns;
    /** How many distinct row layouts the samples describe. */
    private int layoutCount;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Match {
        private String value;
        private String expected;
        private String actual;
        private boolean ok;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PatternSuggestion {
        private String regex;
        /** 1-based positions of the samples this pattern covers. */
        private List<Integer> sampleIndexes;
        private List<Match> matches;
    }
}
