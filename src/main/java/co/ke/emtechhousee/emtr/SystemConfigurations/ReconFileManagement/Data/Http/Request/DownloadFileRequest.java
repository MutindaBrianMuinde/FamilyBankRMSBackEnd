package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.Data.Http.Request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.io.Serializable;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
public class DownloadFileRequest implements Serializable {
    private String fileName;
}
