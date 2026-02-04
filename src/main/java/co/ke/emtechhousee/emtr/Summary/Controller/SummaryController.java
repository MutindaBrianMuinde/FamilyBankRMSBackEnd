package co.ke.emtechhousee.emtr.Summary.Controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;

@Slf4j
@RequiredArgsConstructor
@RequestMapping("api/v1/summary")
@RestController
@CrossOrigin
public class SummaryController {

    @GetMapping("/get-summary-file")
    public ResponseEntity<?> geSummaryFile(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("moduleTypeId") Long moduleTypeId) {
        return ResponseEntity.ok("Summary file generated successfully");
    }
}
