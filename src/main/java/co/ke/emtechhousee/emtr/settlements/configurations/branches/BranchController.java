package co.ke.emtechhousee.emtr.settlements.configurations.branches;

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
    public ResponseEntity<BranchResponse> createBranch(@Valid @RequestBody BranchRequest request) {
        return ResponseEntity.status(201).body(branchService.create(request));
    }

    @PutMapping("/{id}")
    public ResponseEntity<BranchResponse> updateBranch(@PathVariable Long id, @Valid @RequestBody BranchRequest request) {
        return ResponseEntity.ok(branchService.update(id, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BranchResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(branchService.findById(id));
    }

    @GetMapping
    public ResponseEntity<List<BranchResponse>> getAll(@RequestParam(required = false) String keyword) {
        return ResponseEntity.ok(branchService.findAll(keyword));
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<BranchResponse> verify(@PathVariable Long id) {
        return ResponseEntity.ok(branchService.verify(id));
    }
}
