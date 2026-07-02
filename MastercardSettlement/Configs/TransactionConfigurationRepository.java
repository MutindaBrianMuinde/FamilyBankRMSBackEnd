package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Configs;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Report.Mastersetreport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import javax.transaction.Transactional;
import java.util.Optional;

@Repository
public interface TransactionConfigurationRepository extends JpaRepository<TransactionConfiguration, Long> {

    @Transactional
    @Query(nativeQuery = true, value = """
        SELECT * FROM transaction_configuration 
        WHERE(
            REPLACE(actual_name, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(friendly_name, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(gl_number, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
            OR REPLACE(posting, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
       
        )
        
    """)
    Page<TransactionConfiguration> getBySearch(Pageable paging,
                                      @Param("search") String search);


    @Transactional
    @Query(nativeQuery = true, value = "SELECT * from transaction_configuration")
    Page<TransactionConfiguration> getAll(Pageable paging);

    Optional<TransactionConfiguration> findByFriendlyNameAndStatus(String friendlyName, String status);

    @Transactional
    @Query(nativeQuery = true, value = "SELECT * FROM transaction_configuration WHERE status = :status")
    Page<TransactionConfiguration> findByStatus(Pageable paging, @Param("status") String status);

    @Transactional
    @Query(nativeQuery = true, value = """
    SELECT * FROM transaction_configuration 
    WHERE status IN ('pending_verification', 'pending_deletion')
""")
    Page<TransactionConfiguration> findByPendingStatuses(Pageable paging);

    @Transactional
    @Query(nativeQuery = true, value = """
    SELECT * FROM transaction_configuration 
    WHERE (
        REPLACE(actual_name, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
        OR REPLACE(friendly_name, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
        OR REPLACE(gl_number, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
        OR REPLACE(posting, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')
    ) AND status = :status
""")
    Page<TransactionConfiguration> searchByStatusAndSearch(Pageable paging, @Param("search") String search, @Param("status") String status);

    @Transactional
    @Query(nativeQuery = true, value = """
    SELECT * FROM transaction_configuration 
    WHERE (
        REPLACE(actual_name, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
        OR REPLACE(friendly_name, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
        OR REPLACE(gl_number, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%') 
        OR REPLACE(posting, ' ', '') LIKE CONCAT('%', REPLACE(:search, ' ', ''), '%')
    ) AND status IN ('pending_verification', 'pending_deletion')
""")
    Page<TransactionConfiguration> searchByPendingStatusesAndSearch(Pageable paging, @Param("search") String search);

    Optional<TransactionConfiguration> findByActualName(String actualName);
}

