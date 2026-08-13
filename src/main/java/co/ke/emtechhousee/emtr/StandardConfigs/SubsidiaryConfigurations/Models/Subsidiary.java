package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models;

import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Data
@Table(name = "subsidiary")
public class Subsidiary {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String subsidiaryName;
    @Column(nullable = false, unique = true)
    private String subsidiaryCode;
    @Column(nullable = false, unique = true)
    private String shortName;
    private Boolean status = true;
    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private String deletedBy;

}
