package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.Data;

@Data
public class PreviewRequest {
    private String reconType;
    private String fileType;
    private String mgtType;
    private String reconDate;
}
