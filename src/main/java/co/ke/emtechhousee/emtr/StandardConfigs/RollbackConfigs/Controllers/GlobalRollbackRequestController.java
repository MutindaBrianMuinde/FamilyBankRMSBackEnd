package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.CreateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.UpdateRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.VerifyRollbackRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.ProcessingStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.RequestStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories.GlobalRollbackRequestRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Services.GlobalRollbackRequestService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/global-rollbacks")
public class GlobalRollbackRequestController {

    @Autowired
    private GlobalRollbackRequestService service;
    private GlobalRollbackRequestRepository repository;

    @PostMapping("/request")
    public ResponseEntity<GlobalRollbackRequest> createRequest(@RequestBody CreateRollbackRequestDto dto) {
        GlobalRollbackRequest newRequest = service.createRequest(dto);
        return new ResponseEntity<>(newRequest, HttpStatus.CREATED);
    }

    @GetMapping("/all")
    public ResponseEntity<Page<GlobalRollbackRequest>> getAllRequests(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id,desc") String[] sort) {

        Sort.Direction direction = sort.length > 1 && sort[1].equalsIgnoreCase("asc")
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;

        Pageable pageable = PageRequest.of(page, size, Sort.by(direction, sort[0]));

        Page<GlobalRollbackRequest> requests = service.getAllRequests(pageable);
        return ResponseEntity.ok(requests);
    }


    @GetMapping("/{id}")
    public ResponseEntity<GlobalRollbackRequest> getRequestById(@PathVariable Long id) {
        return ResponseEntity.ok(service.getRequestById(id));
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<GlobalRollbackRequest> verifyRequest(@PathVariable Long id, @RequestBody VerifyRollbackRequestDto dto) {
        return ResponseEntity.ok(service.verifyRequest(id, dto));
    }

    @PostMapping("/{id}/process")
    public ResponseEntity<GlobalRollbackRequest> processRequest(@PathVariable Long id) {
        return ResponseEntity.ok(service.processRequest(id));
    }

    @PutMapping("update/{id}")
    public ResponseEntity<GlobalRollbackRequest> updateRequest(@PathVariable Long id, @RequestBody UpdateRollbackRequestDto dto) {
        return ResponseEntity.ok(service.updateRequest(id, dto));
    }
}