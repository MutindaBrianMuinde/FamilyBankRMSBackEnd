package co.ke.emtechhousee.emtr.Auth.Role.entitiescount;

import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Entity
@Table(
        name = "count_entity",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = {"dateOfCount", "countEntityType"})
        }
)
public class CountEntity {
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Id
    private Long id;

    private Long totalCount;

    private Long activeCount;

    private Long inactiveCount;

    private Long deletedCount;

    private Long approvedCount;

    private Long rejectedCount;

    private Long pendingUpdateCount;

    private Long pendingOnboardingCount;

    private LocalDate dateOfCount;

    private CountEntityType countEntityType;

    private LocalDateTime timeOfCount;

}
