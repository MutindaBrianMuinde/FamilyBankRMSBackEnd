package co.ke.emtechhousee.emtr.FloatRecon.repository;

import co.ke.emtechhousee.emtr.FloatRecon.model.BranchConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BranchConfigRepository extends JpaRepository<BranchConfig, Long> {

    List<BranchConfig> findByModuleType_IdAndStatusTrue(Long moduleTypeId);

    /** Find by branch code (primary key for matching with core CSV files) */
    Optional<BranchConfig> findByBranchCodeAndModuleType_Id(Integer branchCode, Long moduleTypeId);

    /** Check if branch code already exists for a module */
    boolean existsByBranchCodeAndModuleType_Id(Integer branchCode, Long moduleTypeId);

    Optional<BranchConfig> findByFloatCodeAndModuleType_Id(String floatCode, Long moduleTypeId);

    Optional<BranchConfig> findBySuperAgencyCodeAndModuleType_Id(String superAgencyCode, Long moduleTypeId);

    Optional<BranchConfig> findByBranchNameIgnoreCaseAndModuleType_Id(String branchName, Long moduleTypeId);

    boolean existsByBranchNameAndModuleType_Id(String branchName, Long moduleTypeId);

    @Query("""
        SELECT b FROM BranchConfig b
        WHERE b.status = true
          AND b.moduleType.id = :moduleTypeId
          AND (:search IS NULL OR :search = '' OR (
               LOWER(b.branchName) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(b.floatCode) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(b.superAgencyCode) LIKE LOWER(CONCAT('%', :search, '%'))
            OR CAST(b.branchCode AS string) LIKE CONCAT('%', :search, '%')
          ))
        ORDER BY b.branchCode ASC
    """)
    Page<BranchConfig> search(@Param("moduleTypeId") Long moduleTypeId,
                              @Param("search") String search,
                              Pageable pageable);
}