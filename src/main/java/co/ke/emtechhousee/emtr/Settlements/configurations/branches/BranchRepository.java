package co.ke.emtechhousee.emtr.Settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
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
public interface BranchRepository extends JpaRepository<Branch, Long> {

    @Query("""
            SELECT CASE WHEN COUNT(DISTINCT b) > 0 THEN true ELSE false END
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE LOWER(COALESCE(b.legacyCode, '')) = LOWER(COALESCE(:legacyCode, ''))
              AND b.subsidiary.id = :subsidiaryId
              AND mt.id = :moduleTypeId
              AND b.currency = :currency
            """)
    boolean existsByLegacyCodeIgnoreCaseAndSubsidiary_IdAndModuleType_IdAndCurrency(@Param("legacyCode") String legacyCode, @Param("subsidiaryId") Long subsidiaryId, @Param("moduleTypeId") Long moduleTypeId, @Param("currency") String currency);

    boolean existsByBranchCodeIgnoreCaseAndIdNot(String branchCode, Long id);

    @Query("""
            SELECT CASE WHEN COUNT(DISTINCT b) > 0 THEN true ELSE false END
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE LOWER(b.branchCode) = LOWER(:branchCode)
              AND mt = :moduleType
              AND b.id <> :id
            """)
    boolean existsByBranchCodeIgnoreCaseAndModuleTypeAndIdNot(@Param("branchCode") String branchCode, @Param("moduleType") ModuleType moduleType, @Param("id") Long id);

    @Query("""
            SELECT CASE WHEN COUNT(DISTINCT b) > 0 THEN true ELSE false END
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE mt.id = :moduleTypeId
              AND b.isHeadOffice = true
            """)
    boolean existsByModuleType_IdAndIsHeadOfficeTrue(@Param("moduleTypeId") Long moduleTypeId);

    @Query("""
            SELECT CASE WHEN COUNT(DISTINCT b) > 0 THEN true ELSE false END
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE mt.id = :moduleTypeId
              AND b.isHeadOffice = true
              AND b.id <> :excludeId
            """)
    boolean existsByModuleType_IdAndIsHeadOfficeTrueAndIdNot(@Param("moduleTypeId") Long moduleTypeId, @Param("excludeId") Long excludeId);

    @Query("""
            SELECT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE mt.id = :moduleTypeId
              AND b.isHeadOffice = true
            ORDER BY b.id ASC
            """)
    List<Branch> findByModuleTypeIdAndIsHeadOfficeTrueOrdered(@Param("moduleTypeId") Long moduleTypeId);

    default Optional<Branch> findFirstByModuleType_IdAndIsHeadOfficeTrue(Long moduleTypeId) {
        return findByModuleTypeIdAndIsHeadOfficeTrueOrdered(moduleTypeId).stream().findFirst();
    }

    @Query("""
            SELECT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE mt.id = :moduleTypeId
              AND b.type = :type
              AND b.isHeadOffice = true
            ORDER BY b.id ASC
            """)
    List<Branch> findByTypeAndIsHeadOfficeTrueAndModuleTypeIdOrdered(@Param("type") BranchType type, @Param("moduleTypeId") Long moduleTypeId);

    default Optional<Branch> findFirstByTypeAndIsHeadOfficeTrueAndModuleType_Id(BranchType type, Long moduleTypeId) {
        return findByTypeAndIsHeadOfficeTrueAndModuleTypeIdOrdered(type, moduleTypeId).stream().findFirst();
    }

	@Query("""
			SELECT b FROM Branch b
			WHERE LOWER(b.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
			   OR LOWER(b.branchCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
			ORDER BY b.id DESC
			""")
	List<Branch> search(String keyword);

	@Query("""
			SELECT b FROM Branch b
			WHERE (:moduleTypeId IS NULL OR EXISTS (SELECT 1 FROM b.moduleTypes mt WHERE mt.id = :moduleTypeId))
			  AND (:subsidiaryId IS NULL OR b.subsidiary.id = :subsidiaryId)
			  AND (:status IS NULL OR b.status = :status)
			  AND (:branchType IS NULL OR b.type = :branchType)
			  AND (
			    :searchValue IS NULL OR :searchValue = '' OR
			    (LOWER(b.name) LIKE LOWER(CONCAT('%', :searchValue, '%')) OR
			    LOWER(b.branchCode) LIKE LOWER(CONCAT('%', :searchValue, '%')) OR
			    LOWER(b.legacyCode) LIKE LOWER(CONCAT('%', :searchValue, '%')) OR
			    LOWER(b.settlementAccount) LIKE LOWER(CONCAT('%', :searchValue, '%')) OR
			    LOWER(b.commissionAccount) LIKE LOWER(CONCAT('%', :searchValue, '%')) OR
			    LOWER(b.fxgainAccount) LIKE LOWER(CONCAT('%', :searchValue, '%')) OR
			    LOWER(b.sharedAccount) LIKE LOWER(CONCAT('%', :searchValue, '%')))
			  )
			""")
	Page<Branch> fetchBranches(@Param("moduleTypeId") Long moduleTypeId, @Param("subsidiaryId") Long subsidiaryId, @Param("status") String status, @Param("searchValue") String searchValue, @Param("branchType") BranchType branchType,
			Pageable pageable
	);

	    @Query("""
            SELECT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE b.branchCode = :pic
              AND b.type = :branchType
              AND mt.id = :id
            ORDER BY b.id ASC
            """)
    List<Branch> findByBranchCodeAndTypeAndModuleTypeIdOrdered(@Param("pic") String pic, @Param("branchType") BranchType branchType, @Param("id") Long id);

    default Optional<Branch> findByBranchCodeAndTypeAndModuleType_Id(String pic, BranchType branchType, Long id) {
        return findByBranchCodeAndTypeAndModuleTypeIdOrdered(pic, branchType, id).stream().findFirst();
    }

	    @Query("""
            SELECT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE LOWER(b.legacyCode) = LOWER(:legacyCode)
              AND mt.id = :moduleTypeId
            ORDER BY b.id ASC
            """)
    List<Branch> findByLegacyCodeIgnoreCaseAndModuleTypeIdOrdered(@Param("legacyCode") String legacyCode, @Param("moduleTypeId") Long moduleTypeId);

    default Optional<Branch> findFirstByLegacyCodeIgnoreCaseAndModuleType_Id(String legacyCode, Long moduleTypeId) {
        return findByLegacyCodeIgnoreCaseAndModuleTypeIdOrdered(legacyCode, moduleTypeId).stream().findFirst();
    }


	    @Query("""
            SELECT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE LOWER(b.name) = LOWER(:name)
              AND mt.id = :moduleTypeId
            ORDER BY b.id ASC
            """)
    List<Branch> findByNameIgnoreCaseAndModuleTypeIdOrdered(@Param("name") String name, @Param("moduleTypeId") Long moduleTypeId);

    default Optional<Branch> findFirstByNameIgnoreCaseAndModuleType_Id(String name, Long moduleTypeId) {
        return findByNameIgnoreCaseAndModuleTypeIdOrdered(name, moduleTypeId).stream().findFirst();
    }

	    @Query("""
            SELECT DISTINCT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE b.type = :type
              AND mt.id = :moduleTypeId
            ORDER BY b.id ASC
            """)
    List<Branch> findAllByTypeAndModuleType_Id(@Param("type") BranchType type, @Param("moduleTypeId") Long moduleTypeId);
    /** Look up the Head Office branch (type = BRANCH, branchCode = "000") for a module. */
    @Query("""
            SELECT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE b.type = :type
              AND b.branchCode = :branchCode
              AND mt.id = :moduleTypeId
            ORDER BY b.id ASC
            """)
    List<Branch> findByTypeAndBranchCodeAndModuleTypeIdOrdered(
            @Param("type") co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType type,
            @Param("branchCode") String branchCode,
            @Param("moduleTypeId") Long moduleTypeId);

    default Optional<Branch> findFirstByTypeAndBranchCodeAndModuleType_Id(
            co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType type,
            String branchCode,
            Long moduleTypeId) {
        return findByTypeAndBranchCodeAndModuleTypeIdOrdered(type, branchCode, moduleTypeId).stream().findFirst();
    }

    @Query("""
            SELECT DISTINCT b
            FROM Branch b
            JOIN b.moduleTypes mt
            WHERE mt = :moduleType
              AND b.branchCode IN :branchCodes
            """)
    List<Branch> findByModuleTypeAndBranchCodeIn(@Param("moduleType") ModuleType moduleType, @Param("branchCodes") Set<String> branchCodes);
}
