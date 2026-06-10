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

	boolean existsByLegacyCodeIgnoreCaseAndSubsidiary_IdAndModuleType_IdAndCurrency(String legacyCode, Long subsidiaryId, Long moduleTypeId, String currency);

	boolean existsByBranchCodeIgnoreCaseAndIdNot(String branchCode, Long id);

	boolean existsByBranchCodeIgnoreCaseAndModuleTypeAndIdNot(String branchCode, ModuleType moduleType, Long id);

	boolean existsByModuleType_IdAndIsHeadOfficeTrue(Long moduleTypeId);

	boolean existsByModuleType_IdAndIsHeadOfficeTrueAndIdNot(Long moduleTypeId, Long excludeId);

	Optional<Branch> findFirstByModuleType_IdAndIsHeadOfficeTrue(Long moduleTypeId);

	Optional<Branch> findFirstByTypeAndIsHeadOfficeTrueAndModuleType_Id(BranchType type, Long moduleTypeId);

	@Query("""
			SELECT b FROM Branch b
			WHERE LOWER(b.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
			   OR LOWER(b.branchCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
			ORDER BY b.id DESC
			""")
	List<Branch> search(String keyword);

	@Query("""
			SELECT b FROM Branch b
			WHERE (:moduleTypeId IS NULL OR b.moduleType.id = :moduleTypeId)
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

	Optional<Branch> findByBranchCodeAndTypeAndModuleType_Id(String pic, BranchType branchType, Long id);

	Optional<Branch> findFirstByLegacyCodeIgnoreCaseAndModuleType_Id(String legacyCode, Long moduleTypeId);


	Optional<Branch> findFirstByNameIgnoreCaseAndModuleType_Id(String name, Long moduleTypeId);

	List<Branch> findAllByTypeAndModuleType_Id(BranchType type, Long moduleTypeId);
    /** Look up the Head Office branch (type = BRANCH, branchCode = "000") for a module. */
    Optional<Branch> findFirstByTypeAndBranchCodeAndModuleType_Id(
            co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType type,
            String branchCode, Long moduleTypeId);

	List<Branch> findByModuleTypeAndBranchCodeIn(ModuleType moduleType, Set<String> branchCodes);
}
