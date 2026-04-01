package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.repo;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.model.NostroFileColumnConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface NostroFileColumnConfigRepo extends JpaRepository<NostroFileColumnConfig, Long> {
}
