package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.enums.KraType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface KraRepository extends JpaRepository<Kra, Long> {
    List<Kra> findAllByPostingDate(Date tranDate);

    void deleteByPostingDate(Date postingDate);

    void deleteByPostingDateAndGlId(Date postingDate, Long glId);
    void deleteByPostingDateGreaterThanEqualAndGlId(Date postingDate, Long glId);

    Page<Kra> findAllByPostingDateAndGlId(Date postingDate, Long glId, Pageable pageable);

    List<Kra> findAllByPostingDateAndKraType(Date postingDate, KraType kraType);
}
