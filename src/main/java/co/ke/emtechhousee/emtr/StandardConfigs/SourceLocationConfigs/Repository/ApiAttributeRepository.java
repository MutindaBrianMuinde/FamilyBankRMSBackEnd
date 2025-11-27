package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiAttribute;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ApiAttributeRepository extends JpaRepository<ApiAttribute, Long> {

    List<ApiAttribute> findBySourceLocationId(Long sourceLocationId);

    void deleteBySourceLocationId(Long sourceLocationId);
}
