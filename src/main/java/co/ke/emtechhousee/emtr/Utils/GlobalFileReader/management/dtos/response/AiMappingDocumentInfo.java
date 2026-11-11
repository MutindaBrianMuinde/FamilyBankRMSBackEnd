package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * How the AI model read the document: which lines it treated as header/footer
 * (and skipped), how many transaction rows it found, and how it identified them.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AiMappingDocumentInfo {
    private Integer transactionCount;
    private List<LineInfo> headerLines = new ArrayList<>();
    private List<LineInfo> footerLines = new ArrayList<>();
    /** Free-text explanation of how the header/footer rows were recognised. */
    private String identification;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LineInfo {
        /** 0-based row position in the document. */
        private Integer line;
        private String text;
    }
}
