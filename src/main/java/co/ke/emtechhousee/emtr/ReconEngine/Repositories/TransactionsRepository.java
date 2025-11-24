package co.ke.emtechhousee.emtr.ReconEngine.Repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface TransactionsRepository extends JpaRepository<Transactions, Long> {
    @Modifying
    @Query("DELETE FROM Transactions t WHERE t.glMaintenance.id >= :glId AND DATE(t.reconDate) = DATE(:reconDate)")
    void deleteByGlMaintenanceIdAndReconDate(Long glId, java.util.Date reconDate);
}
