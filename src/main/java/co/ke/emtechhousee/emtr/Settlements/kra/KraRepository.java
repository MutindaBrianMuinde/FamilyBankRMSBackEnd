package co.ke.emtechhousee.emtr.Settlements.kra;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;

@Repository
public interface KraRepository extends JpaRepository<Kra, Long> {
    List<Kra> findAllByPostingDate(Date tranDate);

    void deleteByPostingDate(Date postingDate);

    void deleteByPostingDateAndGlId(Date postingDate, Long glId);
}
