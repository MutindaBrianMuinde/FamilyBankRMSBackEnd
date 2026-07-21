package co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.GLReconMgt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface GlReconMgtRepo extends JpaRepository<GLReconMgt, Long> {
    @Query("""
        SELECT g
        FROM GLReconMgt g
        LEFT JOIN FETCH g.glMaintenance gm
        WHERE g.reconMgt.id IN :reconMgtIds
    """)
    List<GLReconMgt> findAllByReconMgtIdIn(Collection<Long> reconMgtIds);
    void deleteByReconMgtId(Long reconMgtId);

    Optional<GLReconMgt> findByReconMgt_IdAndGlMaintenance_Id(Long reconMgtId, Long glMaintenanceId);

}
