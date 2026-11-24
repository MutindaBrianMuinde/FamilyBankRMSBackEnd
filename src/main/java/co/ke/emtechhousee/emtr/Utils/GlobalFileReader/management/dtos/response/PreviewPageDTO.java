package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.AiReadQualitySummary;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PreviewPageDTO {
    private String previewId;
    private List<Object> headers;
    private List<List<Object>> rows;
    /** First raw lines of the source file (capped), for original-file previews. */
    private List<String> rawFileLines;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    /** Null when the file was not read by the AI path; otherwise says whether the read is trustworthy. */
    private AiReadQualitySummary aiReadQuality;
}

