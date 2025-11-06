package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;
import java.util.List;

@CrossOrigin
@RestController
@RequestMapping("api/v1/audit")
public class AuditTrailController {

    private final AuditTrailRepo auditTrailRepo;

    public AuditTrailController(AuditTrailRepo auditTrailRepo) {
        this.auditTrailRepo = auditTrailRepo;
    }


    @GetMapping("/get-by-date")
    public ResponseEntity<?> getByDate(@RequestParam("date") Date date,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "10") int size,
                                       @RequestParam(required = false) String sortBy,
                                       @RequestParam(required = false) String direction) {

        Pageable pageable = PageRequest.of(page, size, Sort.by(sortBy, direction));
        List<AuditTrail> data = auditTrailRepo.findByTimestampDate(date, pageable);

        ResponseEntity<List<AuditTrail>> response = new ResponseEntity<>(data, HttpStatus.valueOf(200));
        return response;
    }
}
