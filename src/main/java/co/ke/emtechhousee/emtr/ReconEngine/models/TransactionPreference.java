package co.ke.emtechhousee.emtr.ReconEngine.models;

import jakarta.persistence.*;
import lombok.*;

import java.util.List;

@Entity
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TransactionPreference {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    String email;
    Long moduleTypeId;
    String statusClassificationName;

    @Column(columnDefinition = "TEXT")
    String columnPreference;

}
