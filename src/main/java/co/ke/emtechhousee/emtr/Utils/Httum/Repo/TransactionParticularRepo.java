package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionParticular;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TransactionParticularRepo extends JpaRepository<TransactionParticular, Long> {

    @Query(value = """
    SELECT tp.*
    FROM transaction_particular tp
    JOIN transaction_header th ON tp.headerfk = th.rrn
    WHERE th.status ~* :status
      AND CAST(th.recon_date AS DATE) <= CAST(:reconDate AS DATE)
      AND th.recon_type = :recon_type
    ORDER BY tp.tran_type DESC
""", nativeQuery = true)
    List<TransactionParticular> findPendingTransactionsVerified(
            @Param("recon_type") String recon_type,
            @Param("status") String status,
            @Param("reconDate") String reconDate
    );

    @Query(value = "SELECT tp.* FROM transaction_particular tp " +
            "JOIN transaction_header th ON tp.headerfk = th.rrn " +
            "WHERE th.status ~* :status " +
            "AND CAST(th.recon_date AS DATE) = CAST(:reconDate AS DATE) AND th.recon_type = :recon_type " +
            "ORDER BY tp.tran_type DESC",
            nativeQuery = true)
    List<TransactionParticular> findPendingTransactions(@Param("recon_type") String recon_type, @Param("status") String status, @Param("reconDate") String reconDate);

    @Query(value = "SELECT tp.* FROM transaction_particular tp " +
            "JOIN transaction_header th ON tp.headerfk = th.rrn " +
            "WHERE th.status ~* :status " +
            "AND CAST(th.recon_date AS DATE) = CAST(:reconDate AS DATE) " +
            "AND th.recon_type = :recon_type " +
            "AND ((" +
            "(:recon_type = 'C2B' AND tp.tran_type = 'C') OR " +
            "(:recon_type = 'B2C' AND tp.tran_type = 'C') OR " +
            "(:recon_type = 'B2B' AND tp.tran_type = 'C' AND (tp.narration NOT LIKE '%MERCHANT CHARGES%' OR tp.narration IS NULL)) OR " +
            "(:recon_type = 'B2B' AND tp.tran_type = 'D' AND tp.narration LIKE '%MERCHANT CHARGES%')" +
            ")) " +
            "ORDER BY tp.tran_type DESC",
            nativeQuery = true)
    List<TransactionParticular> findPendingTransactionsDownload(
            @Param("recon_type") String recon_type,
            @Param("status") String status,
            @Param("reconDate") String reconDate);

    @Query(value = "SELECT tp.* FROM transaction_particular tp " +
            "JOIN transaction_header th ON tp.headerfk = th.rrn " +
            "WHERE th.status ~* :status " +
            "AND CAST(th.recon_date AS DATE) <= CAST(:reconDate AS DATE) " +
            "AND th.recon_type = :recon_type " +
            "AND ((" +
            "(:recon_type = 'C2B' AND tp.tran_type = 'C') OR " +
            "(:recon_type = 'B2C' AND tp.tran_type = 'C') OR " +
            "(:recon_type = 'B2B' AND tp.tran_type = 'C' AND (tp.narration NOT LIKE '%MERCHANT CHARGES%' OR tp.narration IS NULL)) OR " +
            "(:recon_type = 'B2B' AND tp.tran_type = 'D' AND tp.narration LIKE '%MERCHANT CHARGES%')" +
            ")) " +
            "ORDER BY tp.tran_type DESC",
            nativeQuery = true)
    List<TransactionParticular> findPendingTransactionsDownloadVerified(
            @Param("recon_type") String recon_type,
            @Param("status") String status,
            @Param("reconDate") String reconDate);

    List<TransactionParticular> findByForAcid(String rrn);


    // Find the headerFK (RRN) for a given TransactionParticular ID
    @Query("SELECT tp.headerFK FROM TransactionParticular tp WHERE tp.id = :id")
    String findHeaderRrnByParticularId(@Param("id") Long id);

    // Count TransactionParticulars associated with a given TransactionHeader RRN
    Long countByHeaderFK(String headerFK);
}
