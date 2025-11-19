package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRLineFilter;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRTrantypeFilter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface GFRLineFilterRepo extends JpaRepository<GFRLineFilter, Long> {
    @Query(nativeQuery = true, value = "select * from gfr_line_filters where filetype_config_id = :id LIMIT 1")
    Optional<GFRLineFilter> findByFileType(Long id);

}
