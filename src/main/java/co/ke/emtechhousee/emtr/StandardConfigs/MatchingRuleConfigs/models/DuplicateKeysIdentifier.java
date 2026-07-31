package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "duplicate_keys_identifiers")
//@Data
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Builder

//@RequiredArgsConstructor
public class DuplicateKeysIdentifier {

    @Id
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "id", nullable = false)
    private MatchingConfig matchingConfig;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "duplicate_keys_source_columns",
            joinColumns = @JoinColumn(name = "duplicate_key_id")
    )
    private List<String> sourceColumns = new ArrayList<>();


    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = "duplicate_keys_dest_columns",
            joinColumns = @JoinColumn(name = "duplicate_key_id")
    )
    private List<String> destinationColumns = new ArrayList<>();
    @Builder.Default
    private Boolean status = true;

    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private String deletedBy;
}
