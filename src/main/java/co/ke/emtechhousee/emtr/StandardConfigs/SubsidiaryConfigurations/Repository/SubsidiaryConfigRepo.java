package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SubsidiaryConfigRepo extends JpaRepository<Subsidiary, Long> {
    Optional<Subsidiary> findBySubsidiaryCode(String code);
    Page<Subsidiary> findByStatus(boolean status, Pageable pageable);

}
