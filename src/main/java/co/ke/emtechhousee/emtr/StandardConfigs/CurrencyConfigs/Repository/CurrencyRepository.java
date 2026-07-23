package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface CurrencyRepository extends JpaRepository<Currency, Long> {

    Optional<Currency> findByCurrencyName(String currencyName);

    Optional<Currency> findFirstByCurrencyNameIgnoreCase(String currencyName);

    boolean existsByCurrencyName(String currencyName);

    Page<Currency> findAll(Pageable pageable);

    @Query("SELECT c FROM Currency c WHERE LOWER(c.currencyName) LIKE LOWER(CONCAT('%', :keyword, '%')) OR LOWER(c.updatedBy) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Currency> searchCurrenciesBy(String keyword, Pageable pageable);

    boolean existsByCurrencyCode(String currencyCode);
}