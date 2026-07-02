package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.MastersetAtmTransactions;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.POS.Mastersetpos;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MastersetIssuingRepo extends JpaRepository<MastersetIssuing,Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM masterset_issuing WHERE   DATE(recon_date) = :reconDate AND  type = :type ORDER BY recon_date DESC")
    List<MastersetIssuing> findByType(
            @Param("reconDate") String reconDate,
            @Param("type") String type

    );


    @Query(nativeQuery = true, value = "SELECT * FROM masterset_issuing WHERE   DATE(recon_date) = :reconDate  ORDER BY recon_date DESC")
    List<MastersetIssuing> findByTypeUpdated(
            @Param("reconDate") String reconDate

    );
    @Query(nativeQuery = true, value = "SELECT * FROM masterset_issuing WHERE DATE(recon_date) = :reconDate AND type IN (:types) ORDER BY recon_date DESC")
    List<MastersetIssuing> findByTypeAndStatuses(
            @Param("reconDate") String reconDate,
            @Param("types") List<String> types
    );

}
