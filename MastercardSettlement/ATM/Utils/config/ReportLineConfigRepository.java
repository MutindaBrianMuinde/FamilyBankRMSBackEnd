package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReportLineConfigRepository extends JpaRepository<ReportLineConfig, Long> {
    List<ReportLineConfig> findByCountryIdAndActiveTrueOrderByDisplayOrder(Long countryId);
    List<ReportLineConfig> findByGroupNameAndActiveTrue(String groupName);
    List<ReportLineConfig> findByGroupNameAndActiveTrueOrderByDisplayOrder(String groupName);
    Optional<ReportLineConfig> findByLineCode(String lineCode);
    List<ReportLineConfig> findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();
    List<ReportLineConfig> findByCurrencyCodeAndActiveTrueOrderByDisplayOrder(String currencyCode);
    List<ReportLineConfig> findByEntryTypeAndActiveTrue(ReportLineConfig.EntryType entryType);

    // New methods for country and currency filtering
    List<ReportLineConfig> findByCountryCodeAndActiveTrueOrderByDisplayOrder(String countryCode);
    List<ReportLineConfig> findByCountryCodeAndCurrencyCodeAndActiveTrueOrderByDisplayOrder(String countryCode, String currencyCode);
    List<ReportLineConfig> findByCountryCodeAndShowInReportTrueAndActiveTrueOrderByDisplayOrder(String countryCode);
}
