package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface McQueryTemplateRepository extends JpaRepository<McQueryTemplate, Long> {

    Optional<McQueryTemplate> findByTemplateCode(String templateCode);

    List<McQueryTemplate> findByActiveTrue();

    List<McQueryTemplate> findByGroupName(String groupName);

    List<McQueryTemplate> findByActiveTrueOrderByGroupNameAscTemplateCodeAsc();

    boolean existsByTemplateCode(String templateCode);
}
