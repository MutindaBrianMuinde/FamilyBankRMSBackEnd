package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TransactionHeaderRepo extends JpaRepository<TransactionHeader, String> {
    Optional<TransactionHeader> findByRrn(@NonNull String rrn);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status=:status AND CAST(recon_date AS DATE)=CAST(:reconDate AS DATE) AND recon_type=:reconType ORDER BY rrn ASC")
    Page<TransactionHeader> getPerStatus(Pageable pageable, String status, String reconDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status=:status AND recon_type=:reconType ORDER BY rrn ASC")
    Page<TransactionHeader> getAllPerStatus(Pageable pageable, String status, String reconType);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status ~* :status AND CAST(recon_date AS DATE) = CAST(:reconDate AS DATE) AND recon_type=:reconType ORDER BY rrn ASC")
    Page<TransactionHeader> getPerStatusAndEnteredDatePosted(Pageable pageable, String status, String reconDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status ~* :status AND CAST(recon_date AS DATE) <= CAST(:reconDate AS DATE) AND recon_type=:reconType ORDER BY rrn ASC")
    Page<TransactionHeader> getPerStatusAndEnteredDate(Pageable pageable, String status, String reconDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE CAST(recon_date AS DATE) BETWEEN CAST(:fromDate AS DATE) AND CAST(:toDate AS DATE)")
    List<TransactionHeader> fetchTransactionsByDate(String fromDate, String toDate);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status = :status AND CAST(recon_date AS DATE) BETWEEN CAST(:fromDate AS DATE) AND CAST(:toDate AS DATE)")
    List<TransactionHeader> fetchTransactionsByStatus(String status, String fromDate, String toDate);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header " +
            "WHERE rrn LIKE CONCAT('%', :searchString, '%') " +
            "   OR CAST(amount AS TEXT) LIKE CONCAT('%', :searchString, '%') " +
            "   OR entered_by LIKE CONCAT('%', :searchString, '%') " +
            "   OR status LIKE CONCAT('%', :searchString, '%') " +
            "   OR CAST(recon_date AS TEXT) LIKE CONCAT('%', :searchString, '%') " +
            "   OR CAST(entered_date AS TEXT) LIKE CONCAT('%', :searchString, '%') " +
            "AND recon_type=:reconType AND status=:status")
    Page<TransactionHeader> searchByReconTypeAndStatus(Pageable pageable, String status, String reconType, String searchString);


    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status ~* :status AND CAST(recon_date AS DATE) = CAST(:reconDate AS DATE) AND recon_type=:reconType ORDER BY rrn ASC")
    List<TransactionHeader> getPerStatusList(String status, String reconDate, String reconType);


    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status = 'verified' AND recon_type = :recon_type")
    List<TransactionHeader> getAllTrans(@Param("recon_type") String recon_type);

    @Query(nativeQuery = true,
            value = "SELECT * FROM transaction_header " +
                    "WHERE status = 'Failed' " +
                    "AND error_description = 'Internal Server Error: Unable to connect' " +
                    "AND retries < 2")
    List<TransactionHeader> findTransactionsForRetry();

    List<TransactionHeader> findByRrnIn(List<String> rrns);

}
