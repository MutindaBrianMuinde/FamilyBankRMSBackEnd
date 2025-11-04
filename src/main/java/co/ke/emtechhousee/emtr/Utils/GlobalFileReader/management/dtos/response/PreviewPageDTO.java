package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response;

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
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
}

