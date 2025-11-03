package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.SubsidiaryConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.math.BigInteger;
import java.util.Optional;

@Repository
public interface SubsidiaryConfigRepo extends JpaRepository<SubsidiaryConfig, Long> {
    Optional<SubsidiaryConfig> findBySubsidiaryCode(String code);
    Page<SubsidiaryConfig> findByStatus(boolean status, Pageable pageable);
    Page<SubsidiaryConfig> findAll(Pageable pageable);
}
