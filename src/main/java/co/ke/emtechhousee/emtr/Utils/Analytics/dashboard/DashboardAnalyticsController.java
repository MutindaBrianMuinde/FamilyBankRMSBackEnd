package co.ke.emtechhousee.emtr.Utils.Analytics.dashboard;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Date;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/dashboard")
@Slf4j
@RequiredArgsConstructor
public class DashboardAnalyticsController {

    private final DashboardAnalyticsService dashboardAnalyticsService;

    /**
     * Get dashboard analytics summary for the logged-in user.
     * 
     * Returns a summary of:
     * - Matched transactions (count, amount, percentage)
     * - Exception transactions (count, amount, percentage) - all non-matched, non-auto-reversal
     * - Auto Reversal transactions (count, amount, percentage)
     * 
     * Also returns available filter options based on user's access rights:
     * - Available subsidiaries
     * - Available modules
     * - Available GL accounts
     * - Available recon dates
     * 
     * @param subsidiaryId Optional filter by subsidiary
     * @param moduleId Optional filter by module
     * @param glAccountId Optional filter by GL account
     * @param startDate Optional start date for date range filter
     * @param endDate Optional end date for date range filter
     * @param date Optional specific recon date (if not provided, uses latest recon date for user's modules)
     * @return Dashboard analytics with summary and filter options
     */
    @GetMapping("/analytics")
    public ResponseEntity<EntityResponse> getDashboardAnalytics(
            @RequestParam(required = false) Long subsidiaryId,
            @RequestParam(required = false) Long moduleId,
            @RequestParam(required = false) Long glAccountId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date endDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") Date date
    ) {
        try {
            EntityResponse response = dashboardAnalyticsService.getDashboardAnalytics(
                    subsidiaryId, moduleId, glAccountId, startDate, endDate, date
            );
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting dashboard analytics: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving dashboard analytics: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Get available filter options for the logged-in user.
     * 
     * Returns:
     * - Available subsidiaries the user can access
     * - Available modules the user can access
     * - Available GL accounts the user can access
     * - Available recon dates (last 30 dates)
     * 
     * @return Filter options
     */
    @GetMapping("/filters")
    public ResponseEntity<EntityResponse> getAvailableFilters() {
        try {
            EntityResponse response = dashboardAnalyticsService.getAvailableFilters();
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting filter options: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving filter options: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }
}
