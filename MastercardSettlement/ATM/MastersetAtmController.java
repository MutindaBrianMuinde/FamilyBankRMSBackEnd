package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.AuthenticationModule.Security.jwt.CurrentUserContext;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.*;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Configs.TransactionConfiguration;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Configs.TransactionConfigurationRepository;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Configs.TransactionConfigurationService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Fx.FxUpdateDTO;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Fx.Fxclass;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Fx.FxclassRepo;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@CrossOrigin
@RestController
@RequestMapping("/master_atm_set")
@Slf4j


public class MastersetAtmController {

    @Autowired
    MastersetAtmService mastersetAtmService;
    @Autowired
    AuditTrailProvider auditTrailProvider;
    @Autowired
    SetService setService;
    @Autowired
    FxclassRepo fxclassRepo;
    @Autowired
    TransactionConfigurationRepository repository;
    @Autowired
    TransactionConfigurationService transactionConfigurationService;
    @Autowired
    SetMgtRepo setMgt;
    @Autowired
    SettWritter settWritter;
    @Autowired
    SetPostingfileWritter setPostingfileWritter;



    @PostMapping("/init")
    public ResponseEntity<?> initRecon(@RequestParam Date date) throws IOException {
        log.info("-------------------------------visa Files loading by - "
                + CurrentUserContext.getCurrentActiveUser().getUsername());

        // Check if the provided date is a Saturday or Sunday
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date);
        int dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK);

        if (dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) {
            String dayName = new SimpleDateFormat("EEEE").format(date);
            String message = "You cannot settle on " + dayName + ".  Check back on Monday";
            log.warn(message);

            // Return a response indicating the error
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage(message);
            response.setStatusCode(200);
            return new ResponseEntity<>(response, HttpStatus.OK);
        }

        Calendar today = Calendar.getInstance();
        Calendar yesterday = Calendar.getInstance();
        yesterday.add(Calendar.DAY_OF_YEAR, -1);

        if (calendar.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                calendar.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)) {
            String message = "You cannot settle on the same day.Checkout Tomorrow!";
            log.warn(message);

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage(message);
            response.setStatusCode(400);
            return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
        }
        // Check if an Fxclass with the same reconDate already exists
        LocalDateTime localDateTime = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        Optional<Fxclass> existingFxclass = fxclassRepo.findByReconDate(localDateTime);

        if (!existingFxclass.isPresent()) {
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Enter the Days Fx Rates before settlement");
            response.setStatusCode(HttpStatus.CONFLICT.value());

            return new ResponseEntity<>(response, HttpStatus.CONFLICT);
        }

        Optional<Fxclass> existingFxclass1 = fxclassRepo.findByReconDateAndStatus(localDateTime, "Y");

        if (!existingFxclass1.isPresent()) {
            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Verify Fx Rates before settlement");
            response.setStatusCode(HttpStatus.CONFLICT.value());

            return new ResponseEntity<>(response, HttpStatus.CONFLICT);
        }


        // Proceed with the usual flow if the day is not Saturday or Sunday
        EntityResponse<Object> response = mastersetAtmService.initiate(date);
        System.out.println(response);

        System.out.println("Getting out of controller");

        return new ResponseEntity<>(response, HttpStatus.OK);
    }



    @GetMapping("/excel/status")
    public ResponseEntity<?> downloadExcelByStatus(HttpServletResponse response,
                                                   @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date dateString


    ) {
        try {


            String formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(dateString);

            response.setContentType("application/octet-stream");
            String fileName = "MastercardSettlement report_for_" + formattedDate + ".xlsx";
            response.setHeader("Content-Disposition", "attachment; filename=" + fileName);


            ByteArrayInputStream excelData = settWritter.generateExcelPerDate(formattedDate);

            ByteArrayResource resource = new ByteArrayResource(excelData.readAllBytes());
            auditTrailProvider.log("MASTERCARD SETTLEEMENT", "Download  excel for MASTERCARD SETTLEEMENT on  " + dateString);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(resource);




        } catch (Exception e) {
            // Log the exception for debugging purposes
            log.error("Failed to generate Excel file: {}", e.getMessage());

            // Return an error response
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(null);
        }
    }
    @GetMapping("/posting/status")
    public ResponseEntity<?> downloadPosting(HttpServletResponse response,
                                             @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date dateString
    ) {
        try {
            String formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(dateString);

            response.setContentType("application/zip");
            String fileName = "Transactions for-" + formattedDate + ".zip";
            response.setHeader("Content-Disposition", "attachment; filename=" + fileName);

            ByteArrayInputStream zipData = setPostingfileWritter.generatePostingZip(formattedDate);

            ByteArrayResource resource = new ByteArrayResource(zipData.readAllBytes());
            auditTrailProvider.log("MASTERCARD SETTLEEMENT", "Download Posting file for MASTERCARD SETTLEMENT on " + formattedDate);

            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(resource);

        } catch (Exception e) {
            log.error("Failed to generate ZIP file: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(null);
        }
    }



    @GetMapping("/report/bystatus/all/pagination")
    public ResponseEntity<Map<String, Object>> fetchData(
            @RequestParam("page") int page,
            @RequestParam("size") int size,
            @RequestParam Date date
    ) {
        try {

            log.info("-------------------------------View    data by - " + CurrentUserContext.getCurrentActiveUser().getEmail());

            Map<String, Object> response
                    = mastersetAtmService.fetchFinacleDataByStatus(page, size,date);

            return new ResponseEntity<>(response, HttpStatus.OK);


        } catch (Exception e) {
            e.printStackTrace();
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }



    @GetMapping("/search/bystatus/all/pagination")
    public ResponseEntity<Map<String, Object>> searchData(
            @RequestParam("page") int page,
            @RequestParam("size") int size,
            @RequestParam String search,
            @RequestParam Date date
    ) {
        try {



            log.info("-------------------------------View    data by - " + CurrentUserContext.getCurrentActiveUser().getEmail());


            Map<String, Object> response
                    = mastersetAtmService.searchFinacleData(page, size,  search,   date);
            auditTrailProvider.log(" MASTERCARD_SETTLEMENT  ", "Searching MASTERCARD_SETTLEMENT  for value " + search+ "  on date "+date);

            return new ResponseEntity<>(response, HttpStatus.OK);
        } catch (Exception e) {
            e.printStackTrace();
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/analytics")
    public ResponseEntity<?> getAnalytics(
            @RequestParam Date date
    ) {
        System.out.println("public ResponseEntity<?> getAnalytics() {");
        try {


            EntityResponse res = mastersetAtmService.getAnalytics(  date);
            return new ResponseEntity<>(res, HttpStatus.OK);

        } catch (Exception e) {
            log.info("Catched Error {} " + e);
            return null;
        }
    }


    @GetMapping("/recon-mgt/by-type-and-date")
    public ResponseEntity<Map<String, Object>> getReconMgtRecordsByType(

    ) {

        String reconName = "MASTERCARD_SETTLEMENT" ;

        List<SetMgt> records = setService.getRecordsByType(reconName);

        Map<String, Object> response = new HashMap<>();
        response.put("message", "Data fetched successfully");
        response.put("statusCode", HttpStatus.OK.value());
        response.put("data", records);

        auditTrailProvider.log( " MASTERCARD SETTLEMENT  ", "Fetching recon management for ",
                "Recon type: " + reconName);


        return new ResponseEntity<>(response, HttpStatus.OK);
    }
    @PostMapping("/create")
    public ResponseEntity<?> createFxclass(
            @RequestParam("reconDate") Date reconDate,
            @RequestParam("amount") Double amount) {
        try {
            // Convert Date to LocalDateTime
            LocalDateTime localDateTime = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();

            // Check if an Fxclass with the same reconDate already exists
            Optional<Fxclass> existingFxclass = fxclassRepo.findByReconDate(localDateTime);

            if (existingFxclass.isPresent()) {
                EntityResponse<Object> response = new EntityResponse<>();
                response.setMessage("Fx for the day has already been entered");
                response.setStatusCode(HttpStatus.CONFLICT.value());

                return new ResponseEntity<>(response, HttpStatus.CONFLICT);
            }

            Fxclass fxclass = Fxclass.builder()
                    .reconDate(localDateTime)
                    .amount(amount)
                    .status("N")
                    .build();

            fxclassRepo.save(fxclass);
            auditTrailProvider.log( " MASTERCARD SETTLEMENT  ", "Creating Fx Rates For Date "+reconDate+" Of "+amount);

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Fxclass data saved successfully");
            response.setStatusCode(HttpStatus.OK.value());

            return new ResponseEntity<>(response, HttpStatus.OK);
        } catch (Exception e) {
            log.error("Error saving Fxclass data: {}", e.getMessage());

            EntityResponse<Object> response = new EntityResponse<>();
            response.setMessage("Failed to save Fxclass data");
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());

            return new ResponseEntity<>(response, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/searchgls/pagination")
    public ResponseEntity<Map<String, Object>> searchgls(
            @RequestParam("page") int page,
            @RequestParam("size") int size,
            @RequestParam("search") String search,
            @RequestParam("status") String status  // Add status param
    ) {
        try {
            log.info("-------------------------------View data by - " + CurrentUserContext.getCurrentActiveUser().getEmail());

            Map<String, Object> response = transactionConfigurationService.searchFinacleData(page, size, search, status);
            auditTrailProvider.log(" MASTERCARD_SETTLEMENT  ", "Searching GLs for value " + search);

            return new ResponseEntity<>(response, HttpStatus.OK);
        } catch (Exception e) {
            e.printStackTrace();
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


    @PostMapping("/createGl")
    public ResponseEntity<Map<String, Object>> createConfiguration(@RequestBody TransactionConfiguration config) {
        // Set status to pending_verification during creation
        config.setStatus("pending_verification");

        // Check if the actualName already exists
        Optional<TransactionConfiguration> existingConfig = repository.findByActualName(config.getActualName());
        if (existingConfig.isPresent()) {
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("message", "Configuration with actualName '" + config.getActualName() + "' already exists.");
            errorResponse.put("statusCode", HttpStatus.CONFLICT.value());
            return new ResponseEntity<>(errorResponse, HttpStatus.CONFLICT);
        }

        // Save the new configuration
        TransactionConfiguration savedConfig = repository.save(config);

        Map<String, Object> response = new HashMap<>();
        response.put("message", "Configuration created successfully");
        response.put("statusCode", HttpStatus.CREATED.value());

        auditTrailProvider.log("MASTERCARD SETTLEMENT", "Creating New GL with name " + savedConfig.getActualName() + " and number "+ savedConfig.getGlNumber());
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }


    @PutMapping("/update/{id}")
    public ResponseEntity<Map<String, Object>> updateConfiguration(
            @PathVariable Long id, @RequestBody TransactionConfiguration updatedConfig) {

        Optional<TransactionConfiguration> optionalConfig = repository.findById(id);
        Map<String, Object> response = new HashMap<>();

        if (optionalConfig.isPresent()) {
            TransactionConfiguration existingConfig = optionalConfig.get();
            existingConfig.setFriendlyName(updatedConfig.getFriendlyName());
            existingConfig.setActualName(updatedConfig.getActualName());
            existingConfig.setGlNumber(updatedConfig.getGlNumber());
            existingConfig.setPosting(updatedConfig.getPosting());

            // Set status to pending_verification during update
            existingConfig.setStatus("pending_verification");

            TransactionConfiguration savedConfig = repository.save(existingConfig);
            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Updating GL   " + savedConfig.getGlNumber() + " to status pending_verification");

            response.put("message", "Transaction configuration updated successfully with status pending_verification");
            response.put("statusCode", HttpStatus.OK.value());
            response.put("data", savedConfig);

            return new ResponseEntity<>(response, HttpStatus.OK);
        } else {
            response.put("message", "Transaction configuration not found");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }

    @DeleteMapping("/delete/{id}")
    public ResponseEntity<Map<String, Object>> deleteConfiguration(@PathVariable Long id) {
        Optional<TransactionConfiguration> optionalConfig = repository.findById(id);
        Map<String, Object> response = new HashMap<>();

        if (optionalConfig.isPresent()) {
            TransactionConfiguration config = optionalConfig.get();
            // Instead of deleting, set status to pending_deletion
            config.setStatus("pending_deletion");

            repository.save(config);  // Save the pending_deletion status
            response.put("message", "Transaction configuration marked for deletion with status pending");
            response.put("statusCode", HttpStatus.OK.value());

            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Marked GL " + config.getGlNumber() + " for deletion with status pending_deletion");

            return new ResponseEntity<>(response, HttpStatus.OK);
        } else {
            response.put("message", "Transaction configuration not found");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }
    @PutMapping("/verify/{id}")
    public ResponseEntity<Map<String, Object>> verifyConfiguration(@PathVariable Long id) {
        Optional<TransactionConfiguration> optionalConfig = repository.findById(id);
        Map<String, Object> response = new HashMap<>();

        if (optionalConfig.isPresent()) {
            TransactionConfiguration config = optionalConfig.get();

            // Handle pending_verification: Verify the record
            if ("pending_verification".equals(config.getStatus())) {
                config.setStatus("verified");  // Change status to verified
                repository.save(config);
                response.put("message", "Transaction configuration verified successfully");
                auditTrailProvider.log("MASTERCARD SETTLEMENT", "Verified GL " + config.getGlNumber());
                response.put("statusCode", HttpStatus.OK.value());

                // Handle pending_deletion: Delete the record
            } else if ("pending_deletion".equals(config.getStatus())) {
                repository.deleteById(id);  // Actually delete the record
                response.put("message", "Transaction configuration deleted successfully");
                auditTrailProvider.log("MASTERCARD SETTLEMENT", "Deleted GL " + config.getGlNumber());
                response.put("statusCode", HttpStatus.OK.value());

            } else {
                response.put("message", "Transaction configuration is not pending fo Verification");
                response.put("statusCode", HttpStatus.BAD_REQUEST.value());
            }

            return new ResponseEntity<>(response, HttpStatus.OK);

        } else {
            response.put("message", "Transaction configuration not found");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }


    @GetMapping("/gl/all/pagination")
    public ResponseEntity<Map<String, Object>> displaygls(
            @RequestParam("page") int page,
            @RequestParam("size") int size,
            @RequestParam("status") String status // Add status param
    ) {
        try {
            log.info("-------------------------------View data by - " + CurrentUserContext.getCurrentActiveUser().getEmail());

            Map<String, Object> response = transactionConfigurationService.fetchFinacleDataByStatus(page, size, status);

            return new ResponseEntity<>(response, HttpStatus.OK);

        } catch (Exception e) {
            e.printStackTrace();
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


//    @PutMapping("/updateFx/{id}")
//    public ResponseEntity<Map<String, Object>> updateFx(
//            @PathVariable Long id, @RequestBody Fxclass updatedConfig) {
//
//        Optional<Fxclass> optionalConfig = fxclassRepo.findById(id);
//        Map<String, Object> response = new HashMap<>();
//
//        if (optionalConfig.isPresent()) {
//            Fxclass existingConfig = optionalConfig.get();
//            existingConfig.setAmount(updatedConfig.getAmount());
//            existingConfig.setStatus("N");
//
//
//            Fxclass savedConfig = fxclassRepo.save(existingConfig);
//            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Updating Fx for date " + updatedConfig.getReconDate());
//
//            response.put("message", "Fx updated successfully");
//            response.put("statusCode", HttpStatus.OK.value());
//
//            return new ResponseEntity<>(response, HttpStatus.OK);
//        } else {
//            response.put("message", " Fx not found");
//            response.put("statusCode", HttpStatus.NOT_FOUND.value());
//            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
//        }
//    }
//    @PutMapping("/verifyfx/{id}")
//    public ResponseEntity<Map<String, Object>> verifyFx(
//            @PathVariable Long id, @RequestBody Fxclass updatedConfig) {
//
//        Optional<Fxclass> optionalConfig = fxclassRepo.findById(id);
//        Map<String, Object> response = new HashMap<>();
//
//        if (optionalConfig.isPresent()) {
//            Fxclass existingConfig = optionalConfig.get();
//            existingConfig.setStatus("Y");
//
//
//            Fxclass savedConfig = fxclassRepo.save(existingConfig);
//            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Verify Fx for date " + updatedConfig.getReconDate());
//
//            response.put("message", "Fx verified successfully");
//            response.put("statusCode", HttpStatus.OK.value());
//
//            return new ResponseEntity<>(response, HttpStatus.OK);
//        } else {
//            response.put("message", " Fx not found");
//            response.put("statusCode", HttpStatus.NOT_FOUND.value());
//            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
//        }
//    }
@PutMapping("/updateFx/{id}")
public ResponseEntity<Map<String, Object>> updateFx(
        @PathVariable Long id, @RequestBody FxUpdateDTO updatedConfig) {

    Optional<Fxclass> optionalConfig = fxclassRepo.findById(id);
    Map<String, Object> response = new HashMap<>();

    if (optionalConfig.isPresent()) {
        Fxclass existingConfig = optionalConfig.get();

        // Update fields from DTO
        existingConfig.setAmount(updatedConfig.getAmount());
        existingConfig.setStatus("N");

        // Save the updated config
        Fxclass savedConfig = fxclassRepo.save(existingConfig);
        auditTrailProvider.log("MASTERCARD SETTLEMENT", "Updating Fx for date " + existingConfig.getReconDate());

        response.put("message", "Fx updated successfully");
        response.put("statusCode", HttpStatus.OK.value());

        return new ResponseEntity<>(response, HttpStatus.OK);
    } else {
        response.put("message", " Fx not found");
        response.put("statusCode", HttpStatus.NOT_FOUND.value());
        return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
    }
}

    @PutMapping("/verifyfx/{id}")
    public ResponseEntity<Map<String, Object>> verifyFx(
            @PathVariable Long id, @RequestBody FxUpdateDTO updatedConfig) {

        Optional<Fxclass> optionalConfig = fxclassRepo.findById(id);
        Map<String, Object> response = new HashMap<>();

        if (optionalConfig.isPresent()) {
            Fxclass existingConfig = optionalConfig.get();

            // Update fields from DTO
            existingConfig.setStatus("Y");

            // Save the updated config
            Fxclass savedConfig = fxclassRepo.save(existingConfig);
            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Verify Fx for date " + existingConfig.getReconDate());

            response.put("message", "Fx verified successfully");
            response.put("statusCode", HttpStatus.OK.value());

            return new ResponseEntity<>(response, HttpStatus.OK);
        } else {
            response.put("message", " Fx not found");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }

    @PutMapping("/initiateRoleback/{id}")
    public ResponseEntity<Map<String, Object>> initiateRoleback(
            @PathVariable Long id, @RequestBody SetMgt updatedConfig) {

        Optional<SetMgt> optionalConfig = setMgt.findById(id);
        Map<String, Object> response = new HashMap<>();

        if (optionalConfig.isPresent()) {
            SetMgt existingConfig = optionalConfig.get();

            // Check if rollback has already been initiated
            if ("Y".equals(existingConfig.getRolebackStatus())) {
                response.put("message", "GeneralRollback for the day has already been initiated");
                response.put("statusCode", HttpStatus.CONFLICT.value());
                return new ResponseEntity<>(response, HttpStatus.CONFLICT);
            }

            // Proceed with initiating rollback
            existingConfig.setRolebackStatus("Y");
            SetMgt savedConfig = setMgt.save(existingConfig);
            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Initiating rollback for date " + savedConfig.getReconDate());

            response.put("message", "GeneralRollback initiated successfully");
            response.put("statusCode", HttpStatus.OK.value());
            return new ResponseEntity<>(response, HttpStatus.OK);
        } else {
            response.put("message", "Settlement not found");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }


    @PostMapping("/completeroleback")
    public ResponseEntity<Map<String, Object>> initRoleback(@RequestParam Date date) throws IOException {

        Map<String, Object> response = new HashMap<>();
        String rollbackStatus = mastersetAtmService.getRolebackStatusByDate(date);

        if ("Y".equals(rollbackStatus)) {
            // Initiate rollback if status is 'Y'
            EntityResponse<Object> serviceResponse = mastersetAtmService.initRoleback(date);

            // Logging the rollback action
            auditTrailProvider.log("MASTERCARD SETTLEMENT", "Completing rollback for date " + date);

            // Response for successful rollback initiation
            response.put("message", "GeneralRollback Completed successfully");
            response.put("statusCode", HttpStatus.OK.value());

            return new ResponseEntity<>(response, HttpStatus.OK);

        } else if ("N".equals(rollbackStatus)) {
            // Response if rollback status is 'N'
            response.put("message", "GeneralRollback has not been initiated");
            response.put("statusCode", HttpStatus.BAD_REQUEST.value());

            return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);

        } else {
            // Response if no record found for the provided date
            response.put("message", "Settlement not found for the given recon date");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());

            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }
    @GetMapping("/rolebacks/all/pagination")
    public ResponseEntity<Map<String, Object>> displarolebacks(
            @RequestParam("page") int page,
            @RequestParam("size") int size
    ) {
        try {
            String status ="Y";

            Map<String, Object> response = setService.fetchFinacleDataByStatus(page, size, status);

            return new ResponseEntity<>(response, HttpStatus.OK);

        } catch (Exception e) {
            e.printStackTrace();
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/fx/all/pagination")
    public ResponseEntity<Map<String, Object>> displayfx(
            @RequestParam("page") int page,
            @RequestParam("size") int size
    ) {
        try {

            Map<String, Object> response = setService.fetchFx(page, size);

            return new ResponseEntity<>(response, HttpStatus.OK);

        } catch (Exception e) {
            e.printStackTrace();
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

}




