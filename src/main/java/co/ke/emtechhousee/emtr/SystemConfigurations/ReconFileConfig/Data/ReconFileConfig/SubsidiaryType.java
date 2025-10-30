package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.ReconFileConfig;

import lombok.*;

import java.io.Serializable;

@Data
@ToString
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SubsidiaryType implements Serializable {
    @Builder.Default
    private String subsidiary = null;
}