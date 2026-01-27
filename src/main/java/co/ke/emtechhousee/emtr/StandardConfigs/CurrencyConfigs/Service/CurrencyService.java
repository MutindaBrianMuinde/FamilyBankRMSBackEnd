package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs.CurrencyRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurrencyService {

    private final CurrencyRepository currencyRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final AuditTrailProvider audit;

    @Transactional
    public void createCurrency(CurrencyRequest request) throws DuplicateKeyException {
        log.info("Creating currency: {}", request.getCurrencyName());

        if (currencyRepository.existsByCurrencyName(request.getCurrencyName())) {
            audit.log("STANDARD CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.FAILED, null, "Failed to create new currency");
            throw new DuplicateKeyException( "Currency already exists");
        }
        Currency currency = new Currency()
;
        BeanUtils.copyProperties(request, currency);
        currency.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currencyRepository.save(currency);
        audit.log("STANDARD CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Created new currency");
    }

    @Transactional
    public Map<String, String> updateCurrency(Long id, CurrencyRequest request) throws ApiException {
        log.info("Updating currency with id: {}", id);

        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND"));

        if (!currency.getCurrencyName().equals(request.getCurrencyName()) &&
                currencyRepository.existsByCurrencyName(request.getCurrencyName())) {
            throw new ApiException(HttpStatus.CONFLICT, "Currency name already exists", "CURRENCY_EXISTS");
        }

        BeanUtils.copyProperties(request, currency, "id", "createdBy", "createdAt");
        currency.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currency.setUpdatedAt(LocalDateTime.now());
        currencyRepository.save(currency);
        return Map.of("message", "Currency updated successfully");
    }



    @Transactional
    public Map<String, String> deleteCurrency(Long id) throws ApiException {
        log.info("Soft deleting currency with id: {}", id);

        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND"));

        currency.setDeletedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currency.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currency.setStatus(false);
        currency.setUpdatedAt(LocalDateTime.now());
        currencyRepository.save(currency);
        audit.log("STANDARD CONFIGURATIONS", AuditEventType.DEACTIVATE, AuditEventStatus.SUCCESS, null, "Deactivated currency configuration");
        return Map.of("message", "Currency deactivated");
    }


    public Currency findById(Long id) {
        return currencyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "RESOURCE_NOT_FOUND"));
    }
}