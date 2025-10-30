package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.io.Serializable;
import java.util.Date;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(of = {"id"})
@DynamicUpdate
@Entity
public class ReconFileManagement implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String reconType;
    private String fileType;
    private Date fileDate;
    private String fileName;
    private Boolean fileLoaded;
    private String remoteFilePath;
    private String localFilePath;
}
