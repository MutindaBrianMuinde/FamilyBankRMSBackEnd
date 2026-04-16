package co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.GLReconMgt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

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

}
