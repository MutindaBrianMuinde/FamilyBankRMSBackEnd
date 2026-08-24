package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SubsidiaryConfigRepo extends JpaRepository<Subsidiary, Long> {
    Optional<Subsidiary> findBySubsidiaryCode(String code);
    Optional<Subsidiary> findBySubsidiaryCodeAndSubsidiaryNameAndShortName(String code, String subsidiaryName, String shortN);
    Optional<Subsidiary> findByShortName(String name);
    Page<Subsidiary> findByStatus(boolean status, Pageable pageable);

    @Query("SELECT s FROM Subsidiary s WHERE " +
            "LOWER(s.subsidiaryName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(s.subsidiaryCode) LIKE LOWER(CONCAT('%', :keyword, '%')) OR " +
            "LOWER(s.shortName) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Subsidiary> searchSubsidiaries(String keyword, Pageable pageable);

    Page<Subsidiary> findAll(Pageable pageable);


    boolean existsByShortNameAndIdNot(String shortName, Long id);
    boolean existsBySubsidiaryCodeAndIdNot(String subsidiaryCode, Long id);
    boolean existsBySubsidiaryNameAndIdNot(String subsidiaryName, Long id);
    boolean existsBySubsidiaryNameOrShortNameOrSubsidiaryCodeAndIdNot(String sub, String shtname, String subcode, Long id);

}
