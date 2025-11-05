package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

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
    public ResponseEntity<?> getByDate(@RequestParam("date") Date date) {
        List<AuditTrail> data = auditTrailRepo.findByTimestampDate(date);
        ResponseEntity<List<AuditTrail>> response = new ResponseEntity<>(data, HttpStatus.valueOf(200));
        return response;
    }
}
