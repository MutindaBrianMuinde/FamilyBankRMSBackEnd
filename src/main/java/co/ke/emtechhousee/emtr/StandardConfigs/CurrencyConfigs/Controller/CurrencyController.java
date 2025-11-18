package co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs.CurrencyRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.DTOs.CurrencyResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Service.CurrencyService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/currencies")
@RequiredArgsConstructor
public class CurrencyController {

    private final CurrencyService currencyService;

    @PostMapping
    public ResponseEntity<ApiResponse<CurrencyResponse>> createCurrency(
            @Valid @RequestBody CurrencyRequest request) {

        CurrencyResponse currency = currencyService.createCurrency(request, "SYSTEM");
        ApiResponse<CurrencyResponse> response = ResponseBuilder.success(
                currency,
                "Currency created successfully"
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<CurrencyResponse>> updateCurrency(
            @PathVariable Long id,
            @Valid @RequestBody CurrencyRequest request) {

        CurrencyResponse currency = currencyService.updateCurrency(id, request, "SYSTEM");
        ApiResponse<CurrencyResponse> response = ResponseBuilder.success(
                currency,
                "Currency updated successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<?>> getAllCurrencies(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "ASC") String direction) {

        Sort sort = direction.equalsIgnoreCase("DESC")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);
        Page<CurrencyResponse> currencies = currencyService.getAllCurrencies(pageable);

        ApiResponse<?> response = ResponseBuilder.paged(
                currencies.getContent(),
                currencies.getNumber(),
                currencies.getTotalElements(),
                currencies.getTotalPages(),
                "Currencies retrieved successfully"
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<CurrencyResponse>> getCurrencyById(@PathVariable Long id) {

        CurrencyResponse currency = currencyService.getCurrencyById(id);
        ApiResponse<CurrencyResponse> response = ResponseBuilder.success(
                currency,
                "Currency retrieved successfully"
        );

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteCurrency(@PathVariable Long id) {

        currencyService.deleteCurrency(id, "SYSTEM");
        ApiResponse<Void> response = ResponseBuilder.success(null, "Currency deleted successfully");

        return ResponseEntity.ok(response);
    }
}
