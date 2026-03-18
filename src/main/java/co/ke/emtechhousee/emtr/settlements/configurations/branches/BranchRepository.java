package co.ke.emtechhousee.emtr.settlements.configurations.branches;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface BranchRepository extends JpaRepository<Branch, Long> {

	boolean existsByLegacyCodeIgnoreCaseAndSubsidiaryIdAndModuleTypeIdAndCurrency(String legacyCode, Long subsidiaryId, Long moduleTypeId, String currency);

	boolean existsByBranchCodeIgnoreCaseAndIdNot(String branchCode, Long id);

	@Query("""
			SELECT b FROM Branch b
			WHERE LOWER(b.name) LIKE LOWER(CONCAT('%', :keyword, '%'))
			   OR LOWER(b.branchCode) LIKE LOWER(CONCAT('%', :keyword, '%'))
			ORDER BY b.id DESC
			""")
	List<Branch> search(String keyword);
}
