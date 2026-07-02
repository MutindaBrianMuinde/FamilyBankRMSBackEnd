package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Fx;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.SetMgt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import javax.transaction.Transactional;
import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public interface FxclassRepo extends JpaRepository<Fxclass, Long> {
    Optional<Fxclass> findByReconDate(LocalDateTime localDateTime);

    Optional<Fxclass> findByReconDateAndStatus(LocalDateTime reconDate, String status);

    @Transactional
    @Query(nativeQuery = true, value = "SELECT * from fxclass ORDER BY recon_date DESC")
    Page<Fxclass> getAll(Pageable paging);
}
