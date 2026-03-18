package co.ke.emtechhousee.emtr.settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.dto.BranchResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("api/v1/branches")
public class BranchController {

    private final BranchService branchService;

    public BranchController(BranchService branchService) {
        this.branchService = branchService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<BranchResponse>> createBranch(@Valid @RequestBody BranchRequest request) {
        return ResponseEntity.status(201).body(branchService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BranchResponse>> updateBranch(@PathVariable Long id, @Valid @RequestBody BranchRequest request) {
        return ResponseEntity.ok(branchService.update(id, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<BranchResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(branchService.findById(id));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<BranchResponse>>> fetchBranches(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String searchValue,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long subsidiaryId
    ) {
        return ResponseEntity.ok(branchService.fetchBranches(page, size, sortBy, direction, status, searchValue, moduleTypeId, subsidiaryId));
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<ApiResponse<BranchResponse>> verify(@PathVariable Long id) {
        return ResponseEntity.ok(branchService.verify(id));
    }
}
