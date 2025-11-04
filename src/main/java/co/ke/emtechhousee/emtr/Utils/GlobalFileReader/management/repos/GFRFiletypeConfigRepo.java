package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRReconTypeConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GFRFiletypeConfigRepo extends JpaRepository<GFRFiletypeConfig, Long> {
    @Query(nativeQuery = true, value = "select * from gfr_filetypes_config where recontype_id = :reconTypeId and file_type = :fileType LIMIT 1")
    Optional<GFRFiletypeConfig> findByReconTypeAndFileType(Long reconTypeId, String fileType);
}
