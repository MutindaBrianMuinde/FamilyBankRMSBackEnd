package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM;

import co.ke.emtechhousee.emtr.CardsRecon.KenswitchAcquiring.KenswitchAcquiring;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MastersetAtmPostingRepo extends JpaRepository<MastersetAtmPosting,Long> {
}
