package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;

import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
public interface ReconFileRepository extends JpaRepository<ReconFileConfig, Long> {

    @Query(value = "SELECT LOWER(TRIM(code)) code FROM recon_file_config WHERE code IS NOT NULL", nativeQuery = true)
    List<String> findAllCodes();

    List<ReconFileConfig> findAllByReconType(@NonNull String reconType);

    Optional<ReconFileConfig> findReconFileConfigByFileNameAndReconType(@NonNull String fileName, @NonNull String reconType);

    Optional<ReconFileConfig> findByReconTypeAndFileType(@NonNull String reconType, @NonNull String fileType);

    @Query(nativeQuery = true, value = "SELECT * FROM recon_file_config WHERE recon_type in ('MPESA_PAYBILL', 'B2C_KENYA', 'KENYA_MKESHO', 'SUPER_AGENCY')")
    List<ReconFileConfig> fetchAllByReconType();

    ReconFileConfig findByReconType(@NonNull String reconType);
    Optional<ReconFileConfig> findByGlMaintenanceIdAndFileType(Long glMaintenanceId, String fileType);

}
