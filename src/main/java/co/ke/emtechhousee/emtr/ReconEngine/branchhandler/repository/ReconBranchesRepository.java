package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository;

import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;


@Repository
public interface ReconBranchesRepository extends JpaRepository<ReconBranches, Long> {
    boolean existsByBranchCode(String branchCode);
    boolean existsByBranchCodeAndIdNot(String branchCode, Long id);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Query("""
        SELECT DISTINCT b FROM ReconBranches b 
        LEFT JOIN FETCH b.glMaintenances gl
        LEFT JOIN FETCH gl.moduleType
        WHERE (:search IS NULL 
        OR LOWER(b.name) LIKE LOWER(CONCAT('%', :search, '%'))
        OR LOWER(b.branchCode) LIKE LOWER(CONCAT('%', :search, '%')))
        """)
    Page<ReconBranches> searchReconBranches(@Param("search") String search, Pageable pageable);

    @Query("""
            SELECT b FROM ReconBranches b
            LEFT JOIN FETCH b.glMaintenances gl
            LEFT JOIN FETCH gl.moduleType
            WHERE b.id = :id
            """)
    Optional<ReconBranches> findByIdWithGls(@Param("id") Long id);

    @Query("""
        SELECT DISTINCT rb FROM ReconBranches rb
        JOIN FETCH rb.glMaintenances gl
        JOIN FETCH gl.moduleType mt
        WHERE mt.id = :moduleTypeId
        ORDER BY rb.name ASC
        """)
    List<ReconBranches> findByModuleTypeIdWithGls(@Param("moduleTypeId") Long moduleTypeId);

//    @Query("""
//        SELECT DISTINCT rb FROM ReconBranches rb
//        JOIN FETCH rb.glMaintenances gl
//        WHERE gl.id IN :glIds
//        """)
//    List<ReconBranches> findReconBranchesEntitiesByGlIds(@Param("glIds") Set<Long> glIds);

    @Query("""
        SELECT DISTINCT rb
        FROM ReconBranches rb
        JOIN rb.glMaintenances gl
        WHERE gl.id IN :glIds
        """)
    List<ReconBranches> findReconBranchesEntitiesByGlIds(@Param("glIds") Set<Long> glIds);

    @Query("""
        SELECT rb.id FROM ReconBranches rb
        JOIN rb.glMaintenances gl
        WHERE gl.id = :glId
        """)
    List<Long> findBranchIdsByGlId(@Param("glId") Long glId);

    @Query("""
        SELECT DISTINCT b FROM ReconBranches b
        LEFT JOIN FETCH b.glMaintenances
        WHERE b.id IN (:ids)
        """)
    List<ReconBranches> findAllByIdWithGls(@Param("ids") Set<Long> ids);
    Optional<ReconBranches> findByBranchCode(String branchCode);
}
