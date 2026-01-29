package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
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

    boolean existsByModuleTypeAndTransactionCategoryAndSourceTypeAndApprovalStatusAndStatusTrue(
            ModuleType moduleType,
            HttumConfig.TransactionCategory transactionCategory,
            HttumConfig.SourceAccountType sourceType,
            HttumConfig.ApprovalStatus approvalStatus);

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
            @Param("status") HttumConfig.ApprovalStatus status);}