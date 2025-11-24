package co.ke.emtechhousee.emtr.Utils.GLBalances.Repo;

//import co.ke.emtechhousee.emtr.C2Bee.Rwanda.Models.C2bRwandaMtnReport;
 import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import com.google.common.io.Files;
import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface GLBalanceRepository extends JpaRepository<GLBalance, Long> {
    Optional<GLBalance> findByReconDateAndReconType(@NonNull Date reconDate, @NonNull String reconType);

    Optional<GLBalance> findByReconDateAndGlAccount(@NonNull Date reconDate, @NonNull String glAccount);

    @Query(nativeQuery = true, value = "SELECT * FROM gl_balance WHERE recon_type = :reconType ORDER BY id DESC")
    List<GLBalance> findAllByReconType(@NonNull String reconType);

    List<GLBalance> findAllByReconTypeAndReconDate(@NonNull String reconType, Date reconDate);

    @Query(nativeQuery = true, value = "SELECT * FROM gl_balance WHERE DATE(recon_date)=:fileDate AND recon_type=:reconType")
    List<GLBalance> fetchByReconDateAndReconType(@NonNull String fileDate, String reconType);
    @Query(nativeQuery = true, value = "select * from gl_balance where recon_date = :formattedReconDate AND recon_type = :company")
    List<GLBalance> fetchTelcoBalancesByDate(Date formattedReconDate,@Param("company") String company);

    @Modifying
    @Query(nativeQuery = true, value = "UPDATE gl_balance SET manual_amount = :amount, exceptions_amount = :exception WHERE DATE(recon_date) = :reconDate AND recon_type = :company")
    void updateBalance(@Param("amount") Double amount, @Param("exception") Double exception, @Param("reconDate") Date reconDate, @Param("company") String company);



    @Query(value = "SELECT * FROM gl_balance WHERE recon_type = :telco AND recon_date = :reconDate", nativeQuery = true)
    List<GLBalance> gllastRecord(@Param("telco") String telco, Date reconDate);
    Optional<GLBalance> findByReconDate(Date reconDate);

//    List<C2bRwandaMtnReport> findByReconDate(String reconDate);

    GLBalance findByGlAccountAndReconDate(String glAccount, Date reconDate);

//    GLBalance findByReconDate(Date date);

    @Query(nativeQuery = true, value = "select * from gl_balance where recon_type= :reconType and DATE (recon_date) between :fromDate and :toDate")
    List<GLBalance> findByReconTypeAndDates(String fromDate, String toDate, String reconType);

    @Query(nativeQuery = true, value = "select * from gl_balance where gl_account= :glAccount and DATE (recon_date) between :fromDate and :toDate")
    List<GLBalance> findByGlAccount(String fromDate, String toDate, String glAccount);

    @Query(nativeQuery = true, value = "select * from gl_balance where DATE (recon_date) between :fromDate and :toDate")
    List<GLBalance> findAllByRange(String fromDate, String toDate);


    @Query(nativeQuery = true, value = "select * from gl_balance where DATE(recon_date) = :reconDate and recon_type = :reconType")
    Optional<GLBalance> getByReconDateAndReconType(String reconDate, String reconType);


    @Query(nativeQuery = true, value = "SELECT * FROM gl_balance WHERE gl_account ='3000110032670' AND recon_date =:date")
    public Optional<GLBalance> findGlBalanceByGlAccountAndReconDate(Date date);


    GLBalance findTopByGlAccountOrderByReconDateDesc(String glAccount);

    @Query(nativeQuery = true, value = "SELECT * FROM gl_balance WHERE DATE(recon_date)=:fileDate AND recon_type=:reconType")
    Optional<GLBalance> checkByReconDateAndReconType(@NonNull String fileDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT * FROM gl_balance WHERE DATE(recon_date)=:reconDate AND recon_type=:reconType")
    Optional<GLBalance> getRecordByReconDateAndReconType(@NonNull String reconDate, String reconType);

    @Query(nativeQuery = true, value = "SELECT c.closing_balance FROM gl_balance c WHERE c.recon_date = :reconDate AND c.recon_type = :reconType AND c.gl_account = :gl")
    Optional<BigDecimal> getByReconDateAndReconTypeAndGl(String reconDate, String gl, String reconType);
    @Modifying
    @Query("DELETE FROM GLBalance g WHERE g.glAccount = :glAccount AND DATE(g.reconDate) >= DATE(:reconDate)")
    void deleteByGlAccountAndReconDate(String glAccount, java.util.Date reconDate);
}
