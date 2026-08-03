package co.ke.emtechhousee.emtr.globaldraft;

import co.ke.emtechhousee.emtr.Auth.User.Request.ApprovalConfigRequest;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.repository.query.Param;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@Slf4j
@CrossOrigin
@RestController
@RequestMapping("api/v1/approval")
@RequiredArgsConstructor
public class ApprovalController {
    private final PoliciesService policesService;
    private final DraftsService draftsService;
    @Operation(summary = "Endpoint to approve  in the system")
    @PostMapping("/approve")
    public ResponseEntity<ApiResponse> approveAll(@Valid @RequestBody ApprovalConfigRequest approvalConfigRequest){
        policesService.approvePolicies(approvalConfigRequest,approvalConfigRequest.updateRecordsType());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,null,201,"Success", LocalDateTime.now().toString()));

    }

    @Operation(summary = "search drafts")
    @GetMapping("/search-drafts")
    public ResponseEntity<ApiResponse> searchDrafts(@RequestParam(required = false) String entityId,
                                                    @RequestParam(required = false) UpdateRecordsType updateRecordsType,
                                                    @RequestParam(defaultValue = "50") int pageSize,
                                                    @RequestParam(defaultValue = "0") int pageNumber){
      Object draft=  draftsService.searchDrafts(entityId,updateRecordsType, PageRequest.of(pageNumber,pageSize));
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,draft,201,"Success",LocalDateTime.now().toString()));
    }


    @Operation(summary = "Endpoint to Get draft by Id")
    @GetMapping("/get-draft-by-id")
    public ResponseEntity<ApiResponse> getDraftById(@Param("id") Long id){
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,draftsService.getDraftById(id),200,"Success",LocalDateTime.now().toString()));
    }
}
