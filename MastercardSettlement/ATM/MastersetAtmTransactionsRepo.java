package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM;

import co.ke.emtechhousee.emtr.CardsRecon.GeneralVisa.GeneralVisaThirdparty;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing.MastersetIssuing;
import co.ke.emtechhousee.emtr.DTO.Analytics;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MastersetAtmTransactionsRepo extends JpaRepository<MastersetAtmTransactions, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM masterset_atm_transactions WHERE   DATE(recon_date) = :reconDate AND (:reconStatus = '*' OR z = :reconStatus) ORDER BY recon_date DESC")
    List<MastersetAtmTransactions> findMatchesByDateAndStatus(
            @Param("reconDate") String reconDate,
            @Param("reconStatus") String z

    );

    @Query(nativeQuery = true, value = "SELECT * FROM masterset_atm_transactions WHERE DATE(recon_date) = :reconDate AND type IN (:types) ORDER BY recon_date DESC")
    List<MastersetAtmTransactions> findByTypeAndStatuses(
            @Param("reconDate") String reconDate,
            @Param("types") List<String> types
    );

    @Query(nativeQuery = true, value = """
    SELECT
                COALESCE( (SELECT SUM(t)  FROM masterset_atm_transactions  WHERE type = 'local'  AND recon_date = :recon_date), 0) AS exceptionAmountFinacle,
                COALESCE( (SELECT SUM(ab)  FROM masterset_atm_transactions   WHERE type <> 'local' AND type <> 'ERROR'  AND recon_date = :recon_date), 0) AS settlementAmount,
                COALESCE( (SELECT SUM(ab)  FROM masterset_atm_transactions   WHERE  type = 'ERROR'   AND recon_date = :recon_date), 0) AS AtmErrors,
         ABS(COALESCE((SELECT SUM(CAST(REPLACE(amount, ',', '') AS DOUBLE)) FROM masterset_atm_posting WHERE description = 'TOTALS' AND currency = '840   U.S. Dollar' AND recon_date = :recon_date), 0)) AS autoReversalAmount1,
               ABS(COALESCE((SELECT SUM(CAST(REPLACE(amount, ',', '') AS DOUBLE)) FROM masterset_atm_posting WHERE description = 'POS' AND currency = '840   U.S. Dollar' AND recon_date = :recon_date), 0)) AS MatchedAmountFin,
               ABS(COALESCE((SELECT SUM(CAST(REPLACE(amount, ',', '') AS DOUBLE)) FROM masterset_atm_posting WHERE description = 'TOTALS' AND currency = '404   Kenyan Shilling' AND recon_date = :recon_date), 0)) AS ExceptionAmount,
               ABS(COALESCE((SELECT SUM(interchange_amount) FROM masterset_atm_posting WHERE description = 'TOTALS' AND currency = '840   U.S. Dollar' AND recon_date = :recon_date), 0)) AS visaAmount,
               ABS(COALESCE((SELECT SUM(interchange_amount) FROM masterset_atm_posting WHERE description = 'TOTALS' AND currency = '404   Kenyan Shilling' AND recon_date = :recon_date), 0)) AS TotalDebitAmount
               
    """)
    Optional<Analytics> getTransactionAnalyticsFor3rdParty(@Param("recon_date") String recon_date);

}
