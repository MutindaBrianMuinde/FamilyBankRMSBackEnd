package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.TQR4;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.IP142110.Ip142110;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface Tqr4Repo extends JpaRepository<Tqr4, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM tqr4 WHERE   DATE(recon_date) = :reconDate  ORDER BY recon_date DESC")
    List<Tqr4> findMatchesByDateAndStatus(
            @Param("reconDate") String reconDate

    );
}
