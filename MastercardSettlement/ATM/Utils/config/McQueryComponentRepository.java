package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface McQueryComponentRepository extends JpaRepository<McQueryComponent, Long> {

    Optional<McQueryComponent> findByComponentCode(String componentCode);

    List<McQueryComponent> findByActiveTrue();

    List<McQueryComponent> findByTableName(String tableName);

    List<McQueryComponent> findByGroupName(String groupName);

    List<McQueryComponent> findByActiveTrueOrderByGroupNameAscComponentCodeAsc();

    boolean existsByComponentCode(String componentCode);
}
