package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFileColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GFRFileColumnConfigRepo extends JpaRepository<GFRFileColumnConfig, Long> {
//    List<GFRFileColumnConfig> findByFileType(GFRFiletypeConfig fileType);
}
