package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.NarrationConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface NarrationConfigRepository extends JpaRepository<NarrationConfig, Long> {

    Optional<NarrationConfig> findByGlEntryConfigId(Long glEntryConfigId);

    void deleteByGlEntryConfigId(Long glEntryConfigId);
}