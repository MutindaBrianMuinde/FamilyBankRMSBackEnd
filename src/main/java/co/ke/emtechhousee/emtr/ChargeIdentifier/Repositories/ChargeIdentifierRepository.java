package co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChargeIdentifierRepository extends JpaRepository<ChargeIdentifier, Long> {
    boolean existsByGlMaintenance_IdAndSourceType(
            Long glMaintenanceId,
            SourceType sourceType
    );

}
