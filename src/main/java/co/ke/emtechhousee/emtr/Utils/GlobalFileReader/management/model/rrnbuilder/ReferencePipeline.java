package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "reference_pipelines")
public class ReferencePipeline {

    @Id
    private Long id;
//
//    @Column(nullable = false, length = 128, unique = true)
//    private String name;
//
//    @Column(length = 512)
//    private String description;
//
//    @Column(name = "global_fallback", length = 128)
//    private String globalFallback;

    @Column(name = "created_by", length = 64)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_by", length = 64)
    private String updatedBy;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @OneToMany(targetEntity = ReferenceRule.class, cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JoinColumn(name = "pipeline_id", referencedColumnName = "id")
    @OrderBy("priorityOrder ASC")
    @Builder.Default
    private List<ReferenceRule> rules = new ArrayList<>();

    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    @JsonIgnore
    private GFRFiletypeConfig filetypeConfig;
}
