package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils;

import co.ke.emtechhousee.emtr.MobileRecon.superAgencyKenya.SupperAgencyKenyaFinacle;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import javax.transaction.Transactional;
import javax.validation.constraints.NotNull;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface SetMgtRepo extends JpaRepository<SetMgt, Long> {


    Optional<SetMgt> findByReconDateAndType(@NonNull Date date, @NonNull String type);


    List<SetMgt> findByType(String type);

    Optional<SetMgt> findByReconDate(Date date);

    @Transactional
    @Query(nativeQuery = true, value = "SELECT * from set_mgt where  roleback_status = :reconStatus ")
    Page<SetMgt> getAll(Pageable paging, @Param("reconStatus") String reconStatus);
}
