package co.ke.emtechhousee.emtr.Auth.User.drafts;


import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import java.io.Serializable;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(of = {"id"})
@DynamicUpdate
@Entity
@Builder
@Table(name = "user_config_draft", uniqueConstraints = {
        @UniqueConstraint(name = "user_email", columnNames = {"email"}),
})

public class DraftTable implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    private Long entityId;

    private UpdateRecordsType updateRecordsType;
@Column(columnDefinition = "TEXT")

    private String updatedData;


}
