package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "reference_pipelines")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class ReferencePipeline {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 128, unique = true)
    private String name;

    @Column(length = 512)
    private String description;

    @Column(name = "global_fallback", length = 128)
    private String globalFallback;

    @Column(name = "created_by", length = 64)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // One pipeline has many rules (ordered!)
    @OneToMany(mappedBy = "pipeline", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("priorityOrder ASC")
    @JsonManagedReference
    @Builder.Default
    private List<ReferenceRule> rules = new ArrayList<>();

    // Optional: link to your main GFR config
//    @OneToOne(mappedBy = "referencePipeline")
//    private GfrConfiguration gfrConfiguration;

    @PreRemove
    private void preRemove() {
        rules.forEach(rule -> rule.setPipeline(null));
    }
}
