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

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status=:status AND DATE(recon_date)=:reconDate AND recon_type=:reconType ORDER BY rrn ASC")
    Page<TransactionHeader> getPerStatus(Pageable pageable, String status, String reconDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT * FROM transaction_header WHERE status=:status AND recon_type=:reconType ORDER BY rrn ASC")
    Page<TransactionHeader> getAllPerStatus(Pageable pageable, String status, String reconType);

    @Query(nativeQuery = true, value = "SELECT * from transaction_header where status regexp :status AND DATE(recon_date)=:reconDate AND recon_type=:reconType ORDER by rrn ASC")
    Page<TransactionHeader> getPerStatusAndEnteredDatePosted(Pageable pageable, String status, String reconDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT * from transaction_header where status regexp :status AND DATE(recon_date) <=:reconDate AND recon_type=:reconType ORDER by rrn ASC")
    Page<TransactionHeader> getPerStatusAndEnteredDate(Pageable pageable, String status, String reconDate, String reconType);

    @Query(nativeQuery = true, value = "select * from transaction_header where DATE(recon_date) between :fromDate and :toDate")
    List<TransactionHeader> fetchTransactionsByDate(String fromDate, String toDate);

    @Query(nativeQuery = true, value = "select * from transaction_header where status= :status and DATE(recon_date) between :fromDate and :toDate")
    List<TransactionHeader> fetchTransactionsByStatus(String status, String fromDate, String toDate);

    // TODO: 7/28/2023 search item
    @Query(nativeQuery = true, value = "SELECT *\n" +
            "FROM transaction_header\n" +
            "WHERE `rrn` LIKE %:searchString%\n" +
            "   OR `amount` LIKE %:searchString%\n" +
            "   OR `entered_by` LIKE %:searchString%\n" +
            "   OR `status` LIKE %:searchString%\n" +
            "   OR `recon_date` LIKE %:searchString%\n" +
            "   OR `entered_date` LIKE %:searchString% AND recon_type=:reconType AND status=:status")
    Page<TransactionHeader> searchByReconTypeAndStatus(Pageable pageable, String status, String reconType, String searchString);


    @Query(nativeQuery = true, value = "SELECT * from transaction_header where status regexp :status AND DATE(recon_date)=:reconDate AND recon_type=:reconType ORDER by rrn ASC")
    List<TransactionHeader> getPerStatusList(String status, String reconDate, String reconType);


    @Query(nativeQuery = true, value = "SELECT * from transaction_header where status = 'verified' AND recon_type = :recon_type")
    List<TransactionHeader> getAllTrans(@Param("recon_type") String recon_type);

    @Query(nativeQuery = true,
            value = "SELECT * FROM transaction_header " +
                    "WHERE status = 'Failed' " +
                    "AND error_description = 'Internal Server Error: Unable to connect' " +
                    "AND retries < 2")
    List<TransactionHeader> findTransactionsForRetry();

    List<TransactionHeader> findByRrnIn(List<String> rrns);

}
