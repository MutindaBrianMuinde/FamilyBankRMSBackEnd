package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import com.opencsv.bean.CsvToBean;
import org.springframework.beans.PropertyValues;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ModuleSessionRepository extends JpaRepository<ModuleSession, Long> {
    List<ModuleSession> findByModuleType_IdOrderBySessionNameAsc(Long moduleTypeId);

    boolean existsByIdAndModuleType_Id(Long sessionId, Long moduleTypeId);
    List<ModuleSession> findByModuleType_Id(Long moduleTypeId);

    List<ModuleSession> findByModuleType_IdOrderBySessionOrderAsc(Long moduleTypeId);

    ModuleSession findByModuleType_IdAndSessionOrder(Long moduleTypeId, Integer sessionOrder);

    Optional<ModuleSession> findFirstByModuleType_IdAndSessionNameIgnoreCase(Long moduleTypeId, String sessionName);

}
