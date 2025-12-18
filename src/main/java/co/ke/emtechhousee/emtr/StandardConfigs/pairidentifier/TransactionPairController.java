package co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier;

import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.records.PairIdentifieRequestDTO;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/gl-maintenance")
public class TransactionPairController {
    private final  TransactionPairIdentifierService transactionPairIdentifierService;
    @PostMapping("/create-transaction-pair-identifier")
    public ResponseEntity<ApiResponse<String>> createTransactionPairIdentifier(@RequestBody PairIdentifieRequestDTO pairIdentifieRequestDTO) {
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true,
                transactionPairIdentifierService.createPairIdentifier(pairIdentifieRequestDTO),HttpStatus.CREATED,
                "Success", LocalDateTime.now()));

    }
    @PutMapping("/update-pair-identifier")

    public ResponseEntity<ApiResponse<String>> updateTransactionPairIdentifier(){
        return ResponseEntity.status(HttpStatus.CREATED).body(new co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ApiResponse<>())
    }
}
