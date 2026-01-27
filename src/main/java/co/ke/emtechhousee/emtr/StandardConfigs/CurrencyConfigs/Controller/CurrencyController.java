package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs.CurrencyRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Service.CurrencyService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/currencies")
@RequiredArgsConstructor
public class CurrencyController {

    private final CurrencyService currencyService;
    private final CurrencyRepository currencyRepository;

    @PostMapping
    public ResponseEntity<?> createCurrency(
            @Valid @RequestBody CurrencyRequest request) {

        currencyService.createCurrency(request);
        return ResponseEntity
                .status(200)
                .body(new resp("Currency created successfully", 200));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> updateCurrency(
            @PathVariable Long id,
            @Valid @RequestBody CurrencyRequest request) {

        Map<String, String> response = currencyService.updateCurrency(id, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<?> getAllCurrencies(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String direction) {

        Sort sort = direction.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<Currency> currencies = currencyRepository.findAll(pageable);
        String feedback = currencies.getContent().isEmpty() ? "No currencies found." : "Currencies fetched successfully.";

        ApiResponse<?> response = ResponseBuilder.paged(
                currencies.getContent(),
                currencies.getNumber(),
                currencies.getTotalElements(),
                currencies.getTotalPages(),
                feedback
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getCurrencyById(@PathVariable Long id) {

        return ResponseEntity.ok(currencyService.findById(id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteCurrency(@PathVariable Long id) {
        Map<String, String> response = currencyService.deleteCurrency(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<?> searchCurrencies(
            @RequestParam String searchValue,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false)  String direction) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<Currency> results = currencyRepository.searchCurrenciesBy(searchValue, pageable);
        String message = results.getContent().isEmpty() ? "No currency found with key word" : "Currency searched fetched.";
        ApiResponse<?> response = ResponseBuilder.paged(results.getContent(), results.getNumber(), results.getTotalElements(), results.getTotalPages(), message);
        return ResponseEntity.ok(response);
    }

    public record resp(String message, Integer statusCode) {
    }
}
