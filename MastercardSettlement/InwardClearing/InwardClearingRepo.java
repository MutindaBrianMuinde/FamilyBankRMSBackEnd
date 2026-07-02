package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.InwardClearing;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.MastersetAtmTransactions;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InwardClearingRepo extends JpaRepository<InwardClearing,Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM inward_clearing WHERE   DATE(recon_date) = :reconDate  ORDER BY recon_date DESC")
    List<InwardClearing> findMatchesByDateAndStatus(
            @Param("reconDate") String reconDate

    );
}
