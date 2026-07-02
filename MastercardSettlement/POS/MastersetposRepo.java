package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.POS;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.MastersetAtmTransactions;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing.MastersetIssuing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MastersetposRepo extends JpaRepository<Mastersetpos, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM mastersetpos WHERE DATE(recon_date) = :reconDate  ORDER BY recon_date DESC")
    List<Mastersetpos> findMatchesByDateAndStatus(
            @Param("reconDate") String reconDate
    );

    @Query(nativeQuery = true, value = "SELECT * FROM mastersetpos WHERE   DATE(recon_date) = :reconDate AND  type = :type ORDER BY recon_date DESC")
    List<Mastersetpos> findByType(
            @Param("reconDate") String reconDate,
            @Param("type") String type

    );
    @Query(nativeQuery = true, value = "SELECT * FROM mastersetpos WHERE   DATE(recon_date) = :reconDate  ORDER BY recon_date DESC")
    List<Mastersetpos> findByTypeUpdated(
            @Param("reconDate") String reconDate

    );

    @Query(nativeQuery = true, value = "SELECT * FROM mastersetpos WHERE DATE(recon_date) = :reconDate AND type IN (:types) ORDER BY recon_date DESC")
    List<Mastersetpos> findByTypeAndStatuses(
            @Param("reconDate") String reconDate,
            @Param("types") List<String> types
    );

//    @Query(nativeQuery = true, value = "SELECT DISTINCT file_id FROM mastersetreport  WHERE (SUBSTRING_INDEX(file_id, '/', -1)NOT IN ('05501', '03301', '06601', '04401', '99301','01301','02301'))" +
//            "AND mystatus !='SEC PRES'  AND  member_id !='00000030982' AND recon_date = :reconDate")
//    List<String> findDistinctFileIdsByTelcomAndReconDate(
//            @Param("reconDate") String reconDate
//    );
//            "AND member_id != '00000030982' " +

    @Query(nativeQuery = true, value = "SELECT file_id " +
        "FROM mastersetreport " +
        "WHERE (SUBSTRING_INDEX(file_id, '/', -1) NOT IN ('05501', '03301', '06601', '04401', '99301','01301','02301')) " +
        "AND mystatus != 'SEC PRES' " +
        "AND mystatus != 'MBG FEE' " +
        "AND trans_func NOT LIKE '%C/B%' " +
        "AND recon_date = :reconDate " +
        "GROUP BY file_id " +
        "HAVING SUM(amount) > 0")
List<String> findDistinctFileIdsByTelcomAndReconDate(
        @Param("reconDate") String reconDate
);

}
