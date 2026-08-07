package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.util.Date;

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

        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<AuditTrail> data = auditTrailRepo.findByTimestampDate(date, pageable);

        String message = data.getContent().isEmpty() ? "No audit logs found." : "audit logs fetched successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), message);
        return ResponseEntity.ok().body(response);
    }
}
