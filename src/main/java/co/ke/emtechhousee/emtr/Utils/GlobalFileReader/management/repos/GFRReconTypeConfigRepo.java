package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRProductConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRReconTypeConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GFRReconTypeConfigRepo extends JpaRepository<GFRReconTypeConfig, Long> {
    @Query(value = "SELECT * FROM gfr_recontypes_config r WHERE r.config_name = :configName  AND r.products_config_id = :productId LIMIT 1",
            nativeQuery = true)
    Optional<GFRReconTypeConfig> findByProductAndConfigName(Long productId, String configName);
}
