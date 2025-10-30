package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;

import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import jakarta.persistence.*;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(of = {"id"})
@DynamicUpdate
@Entity
@Table(uniqueConstraints = {@UniqueConstraint(columnNames = {"fileName", "reconType"})})
@Builder
public class    ReconFileConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String fileName;
    private String fileType;
    private String fileExtension;
    private String reconType;
    private String fileDateFormat;
    @Lob
    private String remoteFilePath;
    @Lob
    private String localFilePath;

    @Column(unique = true)
    private String code;
}
