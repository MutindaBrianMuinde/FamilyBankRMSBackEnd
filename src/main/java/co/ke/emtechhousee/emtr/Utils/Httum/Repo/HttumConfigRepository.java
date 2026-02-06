package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public interface HttumConfigRepository extends JpaRepository<HttumConfig, Long> {


    @Query("SELECT hc FROM HttumConfig hc " +
            "LEFT JOIN FETCH hc.glEntryConfigs ge " +
            "LEFT JOIN FETCH ge.narrationConfig " +
            "WHERE hc.id = :id")
    Optional<HttumConfig> findByIdWithFullConfig(@Param("id") Long id);

    @Query("SELECT hc FROM HttumConfig hc " +
            "LEFT JOIN FETCH hc.glEntryConfigs ge " +
            "LEFT JOIN FETCH ge.narrationConfig " +
            "WHERE hc.moduleType.id = :moduleTypeId " +
            "AND hc.transactionCategory = :category " +
            "AND hc.sourceType = :sourceType " +
            "AND hc.approvalStatus = :status " +
            "AND hc.status = true " +
            "AND hc.deleted = false")
    Optional<HttumConfig> findByModuleTypeIdAndCategoryAndSourceTypeWithGlEntries(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("category") HttumConfig.TransactionCategory category,
            @Param("sourceType") HttumConfig.SourceAccountType sourceType,
            @Param("status") HttumConfig.ApprovalStatus status);

    boolean existsByModuleTypeAndTransactionCategoryAndSourceType(
            ModuleType moduleType,
            HttumConfig.TransactionCategory transactionCategory,
            HttumConfig.SourceAccountType sourceType);

    Optional<HttumConfig> findByModuleTypeAndTransactionCategoryAndSourceTypeAndApprovalStatusAndStatusTrue(
            ModuleType moduleType,
            HttumConfig.TransactionCategory transactionCategory,
            HttumConfig.SourceAccountType sourceType,
            HttumConfig.ApprovalStatus approvalStatus);

    List<HttumConfig> findByDeletedFalse();

    List<HttumConfig> findByApprovalStatusAndDeletedFalse(HttumConfig.ApprovalStatus status);

    // Legacy methods - keep for backward compatibility
    @Query("SELECT hc FROM HttumConfig hc " +
            "LEFT JOIN FETCH hc.glEntryConfigs ge " +
            "LEFT JOIN FETCH ge.narrationConfig " +
            "WHERE hc.moduleType.id = :moduleTypeId " +
            "AND hc.transactionCategory = :category " +
            "AND hc.approvalStatus = :status " +
            "AND hc.status = true " +
            "AND hc.deleted = false")
    Optional<HttumConfig> findByModuleTypeIdAndCategoryWithGlEntries(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("category") HttumConfig.TransactionCategory category,
            @Param("status") HttumConfig.ApprovalStatus status);

    @Query(nativeQuery = true, value =
            "SELECT hc.id, hc.source_type as sourceType, hc.transaction_category as transactionCategory, " +
                    "hc.customer_account_column as customerAccountColumn, hc.status, hc.approval_status as approvalStatus, " +
                    "hc.created_by as createdBy, hc.updated_by as updatedBy, hc.approved_by as approvedBy, " +
                    "hc.rejected_by as rejectedBy, hc.rejection_reason as rejectionReason, " +
                    "hc.created_at as createdAt, hc.updated_at as updatedAt, hc.approved_at as approvedAt, " +
                    "hc.rejected_at as rejectedAt, hc.module_type_id as moduleTypeId, mt.module_name as moduleName " +
                    "FROM httum_config hc " +
                    "LEFT JOIN module_type mt ON mt.id = hc.module_type_id " +
                    "WHERE hc.status = :status " +
                    "AND (" +
                    "    hc.source_type LIKE %:searchString% " +
                    "    OR hc.transaction_category LIKE %:searchString% " +
                    "    OR hc.customer_account_column LIKE %:searchString% " +
                    "    OR hc.approval_status LIKE %:searchString% " +
                    "    OR hc.created_by LIKE %:searchString% " +
                    "    OR hc.approved_by LIKE %:searchString% " +
                    "    OR hc.rejected_by LIKE %:searchString% " +
                    "    OR mt.module_name LIKE %:searchString% " +
                    "    OR hc.source_type LIKE %:searchString% " +
                    "    OR CAST(hc.id AS CHAR) LIKE %:searchString% " +
                    "    OR CAST(hc.module_type_id AS CHAR) LIKE %:searchString%" +
                    ")",
            countQuery = "SELECT COUNT(DISTINCT hc.id) FROM httum_config hc " +
                    "LEFT JOIN module_type mt ON mt.id = hc.module_type_id " +
                    "WHERE hc.status = :status " +
                    "AND (" +
                    "    hc.source_type LIKE %:searchString% " +
                    "    OR hc.transaction_category LIKE %:searchString% " +
                    "    OR hc.customer_account_column LIKE %:searchString% " +
                    "    OR hc.approval_status LIKE %:searchString% " +
                    "    OR hc.created_by LIKE %:searchString% " +
                    "    OR hc.approved_by LIKE %:searchString% " +
                    "    OR hc.rejected_by LIKE %:searchString% " +
                    "    OR mt.module_name LIKE %:searchString% " +
                    "    OR hc.source_type LIKE %:searchString% " +
                    "    OR CAST(hc.id AS CHAR) LIKE %:searchString% " +
                    "    OR CAST(hc.module_type_id AS CHAR) LIKE %:searchString%" +
                    ")")
    Page<Map<String, Object>> searchByStatusAndSearchString(
            Pageable pageable,
            @Param("status") String status,
            @Param("searchString") String searchString
    );
}