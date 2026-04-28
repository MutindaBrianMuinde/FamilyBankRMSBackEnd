package co.ke.emtechhousee.emtr.Auth.Role.entitiescount;

import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.responses.CountResponse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface CountRepository extends JpaRepository<CountEntity, Long> {
    CountResponse findByDateOfCount(LocalDate dateOfCount);

    Optional<CountEntity> findByDateOfCountAndCountEntityType(LocalDate dateOfCount, CountEntityType countEntityType);
}
