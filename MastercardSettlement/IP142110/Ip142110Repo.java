package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.IP142110;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.InwardClearing.InwardClearing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface Ip142110Repo extends JpaRepository<Ip142110, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM ip142110 WHERE   DATE(recon_date) = :reconDate  ORDER BY recon_date DESC")
    List<Ip142110> findMatchesByDateAndStatus(
            @Param("reconDate") String reconDate

    );
}
