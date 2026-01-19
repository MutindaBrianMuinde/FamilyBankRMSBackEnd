package co.ke.emtechhousee.emtr.settlements;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.*;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Getter
@Setter
public class SettlementEntitity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;
}
