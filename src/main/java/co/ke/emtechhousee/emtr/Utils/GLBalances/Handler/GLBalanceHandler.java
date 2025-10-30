package co.ke.emtechhousee.emtr.Utils.GLBalances.Handler;

import co.ke.emtechhousee.emtr.Utils.GLBalances.Data.GLBalancesResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GLBalanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/recon-balances")
@RequiredArgsConstructor
public class GLBalanceHandler {
    private final GLBalanceService glBalanceService;

    @GetMapping("/all-balances")
    public ResponseEntity<GLBalancesResponse> fetchAllBalances(@RequestParam (required = false) String type){
        if(!Objects.equals(type, "undefined")){
            return ResponseEntity.ok().body(this.glBalanceService.fetchAllBalances());
        }else {
            return ResponseEntity.ok().body(this.glBalanceService.fetchAllBalancesByReconType(type));
        }

    }

    @GetMapping("/recon-type")
    public ResponseEntity<GLBalancesResponse> fetchAllBalancesByReconType(@RequestParam (required = false) String type){
        return ResponseEntity.ok().body(this.glBalanceService.fetchAllBalancesByReconType(type));
    }
}
