package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig;


import lombok.*;

import java.io.Serializable;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ReconFileType implements Serializable {
    @Builder.Default
    private String reconType = null;

    @Builder.Default
    private String subsidiary = null;
}
