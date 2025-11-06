package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiHeader;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ApiHeaderRepository extends JpaRepository<ApiHeader, Long> {

    List<ApiHeader> findBySourceLocationId(Long sourceLocationId);

    void deleteBySourceLocationId(Long sourceLocationId);
}
