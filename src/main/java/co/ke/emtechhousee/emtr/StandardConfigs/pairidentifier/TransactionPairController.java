package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifieRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifierSearchResponseDTO;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/gl-maintenance")
public class TransactionPairController {
    private final  TransactionPairIdentifierService transactionPairIdentifierService;
    @PostMapping("/create-transaction-pair-identifier")
    public ResponseEntity<ApiResponse<String>> createTransactionPairIdentifier(@RequestBody PairIdentifieRequestDTO pairIdentifieRequestDTO) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true,
                transactionPairIdentifierService.createPairIdentifier(pairIdentifieRequestDTO),HttpStatus.CREATED.value(),
                "Success", LocalDateTime.now().toString()));

    }
    @PutMapping("/update-pair-identifier")

    public ResponseEntity<ApiResponse<String>> updateTransactionPairIdentifier(@RequestBody PairIdentifieRequestDTO pairIdentifieRequestDTO) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true,transactionPairIdentifierService.update(pairIdentifieRequestDTO),
                HttpStatus.CREATED.value(),"Success",LocalDateTime.now().toString()));
    }

    @GetMapping("/get-pair-identifier-by-id")
    public ResponseEntity<ApiResponse<PairIdentifieRequestDTO>> getById(@RequestParam Long id){
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true,transactionPairIdentifierService.getById(id),HttpStatus.OK.value(),"Success",LocalDateTime.now().toString()));
    }

    @GetMapping("/search-pair-identifiers")
    public ResponseEntity<ApiResponse<PairIdentifierSearchResponseDTO>> searchBy(@RequestParam Long id,
                                                                                 @RequestParam Operator operator,
                                                                                 @RequestParam String sourceColumn,
                                                                                 @RequestParam String destinationColumn,
                                                                                 @RequestParam String matchingConfigRuleId,
                                                                                 @RequestParam LocalDate dateFrom,
                                                                                 @RequestParam LocalDate dateTo,
                                                                                 @RequestParam Integer pageNumber,
                                                                                 @RequestParam Integer pageSize){
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse(true,
                transactionPairIdentifierService.searchPairIdentifiers(id, operator,sourceColumn,destinationColumn,
                        matchingConfigRuleId,dateFrom,dateTo,PageRequest.of(pageNumber,pageSize)),
                HttpStatus.OK.value(),"Success",LocalDateTime.now().toString()));
    }

}
