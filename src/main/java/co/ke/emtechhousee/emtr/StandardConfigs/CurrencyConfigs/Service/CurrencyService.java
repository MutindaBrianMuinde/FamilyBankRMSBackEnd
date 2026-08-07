package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Service;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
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
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurrencyService {

    private final CurrencyRepository currencyRepository;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
    private final AuditEventService auditEvent;

    @Transactional
    public void createCurrency(CurrencyRequest request) throws DuplicateKeyException {
        log.info("Creating currency: {}", request.getCurrencyName());

        if (currencyRepository.existsByCurrencyName(request.getCurrencyName()) || currencyRepository.existsByCurrencyCode(request.getCurrencyCode())) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "CURRENCY_CREATION",
                    String.format("Currency creation failed: name '%s' or code '%s' already exists", request.getCurrencyName(), request.getCurrencyCode()),
                    "Currency", null, request.getCurrencyName(), (Map<String,Object>) null);
            throw new DuplicateKeyException( "Currency already exists");
        }
        Currency currency = new Currency()
;
        BeanUtils.copyProperties(request, currency);
        currency.setCreatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        Currency saved = currencyRepository.save(currency);
        
        // CREATE: full entity snapshot in metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "CURRENCY_CREATED",
                String.format("Currency '%s' created", saved.getCurrencyName()),
                "Currency", "currency_" + saved.getId(), saved.getCurrencyName(), Map.of(
                        "currencyId", saved.getId(),
                        "currencyName", saved.getCurrencyName(),
                        "currencyCode", saved.getCurrencyCode() != null ? saved.getCurrencyCode() : "",
                        "status", saved.getStatus(),
                        "createdBy", saved.getCreatedBy() != null ? saved.getCreatedBy() : ""
                ));
    }

    @Transactional
    public Map<String, String> updateCurrency(Long id, CurrencyRequest request) throws ApiException {
        log.info("Updating currency with id: {}", id);

        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "CURRENCY_MODIFIED",
                            String.format("Currency update failed: currency with id %s not found", id),
                            "Currency", "currency_" + id, null, (Map<String,Object>) null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND");
                });

        // Capture BEFORE state
        Currency before = new Currency();
        before.setId(currency.getId());
        before.setCurrencyName(currency.getCurrencyName());
        before.setCurrencyCode(currency.getCurrencyCode());
        before.setStatus(currency.getStatus());

        if (!currency.getCurrencyName().equals(request.getCurrencyName()) &&
                currencyRepository.existsByCurrencyName(request.getCurrencyName())) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "CURRENCY_MODIFICATION",
                    String.format("Currency update failed: name '%s' already exists", request.getCurrencyName()),
                    "Currency", "currency_" + id, currency.getCurrencyName(), (Map<String,Object>) null);
            throw new ApiException(HttpStatus.CONFLICT, "Currency name already exists", "CURRENCY_EXISTS");
        }

        BeanUtils.copyProperties(request, currency, "id", "createdBy", "createdAt");
        currency.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currency.setUpdatedAt(LocalDateTime.now());
        Currency saved = currencyRepository.save(currency);

        // Capture AFTER state
        Currency after = new Currency();
        after.setId(saved.getId());
        after.setCurrencyName(saved.getCurrencyName());
        after.setCurrencyCode(saved.getCurrencyCode());
        after.setStatus(saved.getStatus());

        // UPDATE: before/after overload, null metadata (no workflow context here)
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "CURRENCY_MODIFIED",
                String.format("Currency '%s' updated", saved.getCurrencyName()),
                "Currency", "currency_" + saved.getId(), saved.getCurrencyName(),
                before, after, (Map<String,Object>) null);

        return Map.of("message", "Currency updated successfully");
    }



    @Transactional
    public Map<String, String> deleteCurrency(Long id) throws ApiException {
        log.info("Soft deleting currency with id: {}", id);

        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "CURRENCY_DELETION",
                            String.format("Currency deletion failed: currency with id %s not found", id),
                            "Currency", "currency_" + id, null, (Map<String,Object>) null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "CURRENCY_NOT_FOUND");
                });

        // DELETE: capture full state before deletion for rollback
        Map<String, Object> deletedState = new HashMap<>();
        deletedState.put("currencyId", currency.getId());
        deletedState.put("currencyName", currency.getCurrencyName());
        deletedState.put("currencyCode", currency.getCurrencyCode() != null ? currency.getCurrencyCode() : "");
        deletedState.put("statusBeforeDelete", currency.getStatus());
        
        String currencyName = currency.getCurrencyName();
        currency.setDeletedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currency.setUpdatedBy(subsidiaryConfigImpl.getFullNameOrEmail());
        currency.setStatus(false);
        currency.setUpdatedAt(LocalDateTime.now());
        currencyRepository.save(currency);

        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "CURRENCY_DELETED",
                String.format("Currency '%s' deleted (soft)", currencyName),
                "Currency", "currency_" + id, currencyName, deletedState);
        
        return Map.of("message", "Currency deactivated");
    }


    public Currency findById(Long id) {
        Currency currency = currencyRepository.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "CURRENCY_VIEWING",
                            String.format("Currency view failed: currency with id %s not found", id),
                            "Currency", "currency_" + id, null, (Map<String,Object>) null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Currency not found", "RESOURCE_NOT_FOUND");
                });
        
        // VIEW (single): null metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "CURRENCY_VIEWED",
                String.format("Currency '%s' viewed", currency.getCurrencyName()),
                "Currency", "currency_" + id, currency.getCurrencyName(), (Map<String,Object>) null);
        
        return currency;
    }
}