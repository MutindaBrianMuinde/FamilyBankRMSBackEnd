package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs.CurrencyRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs.CurrencyResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurrencyService {

    private final CurrencyRepository currencyRepository;

    @Transactional
    public CurrencyResponse createCurrency(CurrencyRequest request, String createdBy) {
        log.info("Creating currency: {}", request.getCurrencyName());

        if (currencyRepository.existsByCurrencyName(request.getCurrencyName())) {
            throw new ApiException(HttpStatus.CONFLICT, "Currency already exists", "CURRENCY_EXISTS");
        }

        Currency currency = Currency.builder()
                .currencyName(request.getCurrencyName())
                .status(request.getStatus() != null ? request.getStatus() : true)
                .createdBy(createdBy)
                .build();

        Currency saved = currencyRepository.save(currency);
        return mapToResponse(saved);
    }

    @Transactional
    public CurrencyResponse updateCurrency(Long id, CurrencyRequest request, String updatedBy) {
        log.info("Updating currency with id: {}", id);

        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND"));

        if (!currency.getCurrencyName().equals(request.getCurrencyName()) &&
                currencyRepository.existsByCurrencyName(request.getCurrencyName())) {
            throw new ApiException(HttpStatus.CONFLICT, "Currency name already exists", "CURRENCY_EXISTS");
        }

        currency.setCurrencyName(request.getCurrencyName());
        if (request.getStatus() != null) {
            currency.setStatus(request.getStatus());
        }
        currency.setUpdatedBy(updatedBy);

        Currency updated = currencyRepository.save(currency);
        return mapToResponse(updated);
    }

    @Transactional(readOnly = true)
    public Page<CurrencyResponse> getAllCurrencies(Pageable pageable) {
        log.info("Fetching all currencies");
        return currencyRepository.findAll(pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public CurrencyResponse getCurrencyById(Long id) {
        log.info("Fetching currency with id: {}", id);
        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND"));
        return mapToResponse(currency);
    }

    @Transactional
    public void deleteCurrency(Long id, String deletedBy) {
        log.info("Soft deleting currency with id: {}", id);

        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND"));

        currency.setDeletedBy(deletedBy);
        currencyRepository.delete(currency);
    }

    private CurrencyResponse mapToResponse(Currency currency) {
        return CurrencyResponse.builder()
                .id(currency.getId())
                .currencyName(currency.getCurrencyName())
                .status(currency.getStatus())
                .createdAt(currency.getCreatedAt())
                .updatedAt(currency.getUpdatedAt())
                .createdBy(currency.getCreatedBy())
                .updatedBy(currency.getUpdatedBy())
                .build();
    }
}