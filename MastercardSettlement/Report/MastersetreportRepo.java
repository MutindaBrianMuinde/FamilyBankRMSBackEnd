package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report;

import co.ke.emtechhousee.emtr.CardsRecon.KenswitchAcquiring.KenswitchAcquiring;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Issuing.MastersetIssuing;
import co.ke.emtechhousee.emtr.DTO.Analytics;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import javax.transaction.Transactional;
import java.util.List;
import java.util.Optional;

@Repository
public interface MastersetreportRepo extends JpaRepository<Mastersetreport, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM mastersetreport WHERE   DATE(recon_date) = :reconDate AND telcom = :telcom ORDER BY recon_date DESC")
    List<Mastersetreport> findByType(
            @Param("reconDate") String reconDate,
            @Param("telcom") String telcom

    );
    @Query(nativeQuery = true, value = "SELECT * FROM mastersetreport WHERE   DATE(recon_date) = :reconDate AND mystatus = :mystatus ORDER BY recon_date DESC")
    List<Mastersetreport> findByMystatus(
            @Param("reconDate") String reconDate,
            @Param("mystatus") String mystatus

    );

    @Transactional
    @Query(nativeQuery = true, value = "SELECT * from mastersetreport where  recon_date = :recon_date  order by recon_date DESC")
    Page<Mastersetreport> getAll(Pageable paging, @Param("recon_date") String recon_date);

    @Transactional
    @Query(nativeQuery = true, value = """
        SELECT * FROM mastersetreport 
        WHERE recon_date = :recon_date 
        AND (
            REPLACE(amount, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(country, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(counts, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(file_id, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(member_id, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(mystatus, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(posted_on, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(recon_amount, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(recon_amount_details, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(recon_currency_code, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(recon_date, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')
            OR REPLACE(trans_fee, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')
            OR REPLACE(trans_fee_currency_code, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')
            OR REPLACE(trans_fee_details, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')
            OR REPLACE(trans_func, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')

        )
        ORDER BY trans_func DESC, country DESC
    """)
    Page<Mastersetreport> getBySearch(Pageable paging,
                                         @Param("search") String search,
                                         @Param("recon_date") String recon_date);

    @Query(nativeQuery = true, value = """
    SELECT 
        COUNT(*) AS AllData, 
        COUNT(CASE WHEN recon_amount_details = 'DR' THEN 1 END) AS MatchedData,
        COUNT(CASE WHEN recon_amount_details = 'CR' THEN 1 END) AS ExceptionData,
        SUM(CASE WHEN recon_amount_details = 'DR' THEN amount ELSE 0 END) AS MatchedAmount, 
        SUM(CASE WHEN recon_amount_details = 'CR' THEN amount ELSE 0 END) AS ExceptionAmount, 
        recon_date AS reconDate 
    FROM mastersetreport 
    WHERE recon_date = :recon_date
    """)
    Optional<Analytics> getTransactionAnalytics(@Param("recon_date") String recon_date);


}


