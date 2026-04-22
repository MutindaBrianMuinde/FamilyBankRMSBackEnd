package co.ke.emtechhousee.emtr.Auth.Role.entitiescount;

import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.enums.CountEntityType;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/role-count")
@RequiredArgsConstructor
public class CountController {
    private final CountService roleCountService;
    @GetMapping("/get-role-count")
    public ResponseEntity<ApiResponse> getRolesCount(@RequestParam(required = false)LocalDate dateOfCount, @RequestParam CountEntityType countEntityType) {
        return ResponseEntity.ok(new ApiResponse<>(true,roleCountService.getRoleCount(dateOfCount,countEntityType),
                200,"Role counts retrieved successfully", LocalDateTime.now().toString()));
    }


}
