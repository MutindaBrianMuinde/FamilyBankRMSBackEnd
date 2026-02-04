package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.GlEntryConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GlEntryConfigRepository extends JpaRepository<GlEntryConfig, Long> {

    List<GlEntryConfig> findByHttumConfigIdOrderByEntryOrder(Long httumConfigId);

    void deleteByHttumConfigId(Long httumConfigId);
}