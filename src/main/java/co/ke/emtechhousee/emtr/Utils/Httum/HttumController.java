package co.ke.emtechhousee.emtr.Utils.Httum;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.ExceptionHandling.ExceptionLogger;
import co.ke.emtechhousee.emtr.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionHeader;
import co.ke.emtechhousee.emtr.Utils.Httum.Model.TransactionParticular;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.TransactionHeaderRepo;
import co.ke.emtechhousee.emtr.Utils.Httum.Repo.TransactionParticularRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/httum")
@Slf4j
@RequiredArgsConstructor
public class HttumController {

    @Autowired
    private HttumService httumService;
    @Autowired
    AuditTrailProvider auditTrailProvider;
    @Autowired
    TransactionHeaderRepo transactionHeaderRepo;
    private final ExceptionLogger exceptionLogger;

    @Autowired
    TransactionParticularRepo transactionParticularRepo;
    @Autowired
    TransactionService transactionService;




    @GetMapping("/all/paginated")
    public ResponseEntity<Map<String, Object>> fetchHttumData(
            @RequestParam("page") int page,
            @RequestParam("size") int size,
            @RequestParam String moduleName,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam("status") String status
    ) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            String formattedDate = sdf.format(date);

            List<TransactionHeader> products;
            Pageable paging = PageRequest.of(page, size);
//            status = status.equals("Pending") ? "Pending|Manual" : status;
            System.out.println("Status is: " + status);
            if (status.equalsIgnoreCase("pending") || status.equalsIgnoreCase("verified")){
                Page<TransactionHeader> pageTuts = transactionHeaderRepo.getPerStatusAndEnteredDate(paging, status, formattedDate, moduleName);
                products = pageTuts.getContent();
                Map<String, Object> response = new HashMap<>();
                response.put("data", products);
                response.put("currentPage", pageTuts.getNumber());
                response.put("totalItems", pageTuts.getTotalElements());
                response.put("totalPages", pageTuts.getTotalPages());
                return new ResponseEntity<>(response, HttpStatus.OK);
            }else {
                Page<TransactionHeader> pageTuts = transactionHeaderRepo.getPerStatusAndEnteredDatePosted(paging, status, formattedDate, moduleName);

                products = pageTuts.getContent();
                Map<String, Object> response = new HashMap<>();
                response.put("data", products);
                response.put("currentPage", pageTuts.getNumber());
                response.put("totalItems", pageTuts.getTotalElements());
                response.put("totalPages", pageTuts.getTotalPages());
                return new ResponseEntity<>(response, HttpStatus.OK);
            }
        } catch (Exception e) {
            exceptionLogger.logError(e.getMessage());
            return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }


    @PutMapping("/mark/exceptions")
    public ResponseEntity<EntityResponseHttum> markCharges(@RequestBody List<Long> exceptions

    )

    {

            EntityResponseHttum response = httumService.markForVerification(exceptions);

            System.out.println(response);

            System.out.println("Getting out of controller");

            return new ResponseEntity<>(response, HttpStatus.OK);

    }

    @PutMapping("/verify/exceptions")
    public ResponseEntity<EntityResponseHttum> verifyExceptions(@RequestBody List<Long> exceptions


    )

    {

            EntityResponseHttum response = httumService.verifyExceptions(exceptions);

            System.out.println(response);

            System.out.println("Getting out of controller");

            return ResponseEntity
                .status(response.getStatusCode())
                .body(response);



    }

    @GetMapping("/transactions")
    public ResponseEntity<?> getTransactionsByStatus(
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date,
            @RequestParam Long moduleId,
            @RequestParam String verifiedFlag,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        try {
            Pageable pageable = PageRequest.of(page, size);
            EntityResponse response = httumService.getTransactionsByStatus(
                    date, moduleId,verifiedFlag, pageable);
            return new ResponseEntity<>(response, HttpStatus.valueOf(response.getStatusCode()));
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            EntityResponse errorResponse = new EntityResponse();
            errorResponse.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            errorResponse.setMessage("Error retrieving transactions: " + e.getMessage());
            return new ResponseEntity<>(errorResponse, HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    @GetMapping("/download")
    public ResponseEntity<Resource> downloadTransactionExcel(
            @RequestParam String telcom,
            @RequestParam String postStatus,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") Date date
    ) throws IOException {

        List<Object[]> rows = httumService.getTransactionRowsForExcel(telcom,postStatus, date);
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet(postStatus + "_Transactions");

        // Create a bold font for headers
        Font headerFont = workbook.createFont();
        headerFont.setBold(true);

        // Create a style for headers with bold font
        CellStyle headerStyle = workbook.createCellStyle();
        headerStyle.setFont(headerFont);

        // Create a style for "Copy text area" column with brown background
        CellStyle brownBackgroundStyle = workbook.createCellStyle();
        brownBackgroundStyle.setFillForegroundColor(IndexedColors.GREY_40_PERCENT.getIndex());
        brownBackgroundStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        // Define headers up to column L
        String[] headers = {
                "Account No", "Branch", "Crncy", "part tran type", "amount",
                "tran particular", "value date", "Copy text area", "Column I", "Column J", "Column K", "Column L"
        };
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        // Populate data rows
        int rowNum = 1;
        for (Object[] rowData : rows) {
            Row row = sheet.createRow(rowNum);

            // Populate columns A-G, I, K with rowData
            for (int i = 0; i < rowData.length; i++) {
                if (i != 7 && i != 9 && i != 11) { // Skip H (7), J (9), L (11)
                    if (rowData[i] != null) {
                        Cell cell = row.createCell(i);
                        if (rowData[i] instanceof Double) {
                            cell.setCellValue((Double) rowData[i]);
                        } else {
                            cell.setCellValue(rowData[i].toString());
                        }
                    }
                }
            }

            // Set J (index 9) with the IF formula
            Cell jCell = row.createCell(9);
            String jFormula = String.format("IF(LEN(A%d)<12,\"      \",\"    \")", rowNum + 1);
            jCell.setCellFormula(jFormula);

            // Set L (index 11) with the padding formula
            Cell lCell = row.createCell(11);
            String lFormula = String.format("F%d&(REPT(\" \",133-LEN(F%d)))", rowNum + 1, rowNum + 1);
            lCell.setCellFormula(lFormula);
            Cell mCell = row.createCell(12);
            String mFormula = String.format("REPT(\" \",17-LEN(E%d))&E%d", rowNum + 1, rowNum + 1);
            mCell.setCellFormula(mFormula);

            // Set H (index 7) with the CONCATENATE formula
            Cell formulaCell = row.createCell(7);
            String formula = String.format("CONCATENATE(A%d,J%d,C%d,B%d,\"     \",D%d,M%d,L%d,G%d,K%d)",
                    rowNum + 1, rowNum + 1, rowNum + 1, rowNum + 1, rowNum + 1, rowNum + 1, rowNum + 1, rowNum + 1, rowNum + 1);
            formulaCell.setCellFormula(formula);
            formulaCell.setCellStyle(brownBackgroundStyle);

            rowNum++;
        }

        // Auto-size all columns except H, J, L
        for (int i = 0; i < headers.length; i++) {
            if (i != 7 && i != 9 && i != 11) { // Skip formula columns
                sheet.autoSizeColumn(i);
            }
        }

        // Manually set widths for formula columns
        sheet.setColumnWidth(7, 30000); // H: Copy text area
        sheet.setColumnWidth(9, 3000);  // J: IF formula

        // Write workbook to byte array
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        workbook.write(outputStream);
        workbook.close();
        byte[] fileBytes = outputStream.toByteArray();

        // Set headers for Excel download
        ByteArrayResource resource = new ByteArrayResource(fileBytes);
        HttpHeaders headersHttp = new HttpHeaders();
        headersHttp.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=TTUM_FILE_GENERATION.xlsx");
        headersHttp.add(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate");
        headersHttp.add(HttpHeaders.PRAGMA, "no-cache");
        headersHttp.add(HttpHeaders.EXPIRES, "0");

        return ResponseEntity.ok()
                .headers(headersHttp)
                .contentLength(fileBytes.length)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(resource);
    }



    @PostMapping("/post")
public ResponseEntity<List<TransactionResponse>> postATMHTTUMToFinacle(
            @RequestParam String telcom

            ) throws ParseException {
    List<TransactionHeader> httumheaders = transactionHeaderRepo.getAllTrans(telcom);

    System.out.println("Fetched from DB: " + httumheaders);

    List<TransactionResponse> responses = this.transactionService.processBulkTransactionRecords(httumheaders);

    return ResponseEntity.ok().body(responses);
}



    @GetMapping("/search")
    public ResponseEntity<?> searchHttmRecord(@RequestParam int page,@RequestParam int size,@RequestParam String status,@RequestParam String telcom,@RequestParam String searchValue){
        try {
            EntityResponseHttum response=httumService.searchHttm( page,size, status,telcom, searchValue);

            return new ResponseEntity<>(response, HttpStatus.OK);
        }catch (Exception e){
            log.error("Caught exception "+e);
            return null;
        }
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<Map<String, Object>> updateTransaction(
            @PathVariable Long id, @RequestBody TransactionParticular updateDetaiols) {

        Optional<TransactionParticular> optionalConfig = transactionParticularRepo.findById(id);
        Map<String, Object> response = new HashMap<>();

        if (optionalConfig.isPresent()) {
            TransactionParticular existingConfig = optionalConfig.get();
            existingConfig.setForAcid(updateDetaiols.getForAcid());
            existingConfig.setAccCurrency(updateDetaiols.getAccCurrency());
            existingConfig.setSolId(updateDetaiols.getSolId());
            existingConfig.setTranType(updateDetaiols.getTranType());
            existingConfig.setAmount(updateDetaiols.getAmount());
            existingConfig.setNarration(updateDetaiols.getNarration());
            TransactionParticular savedConfig = transactionParticularRepo.save(existingConfig);

            response.put("message", "Transaction updated successfully");
            response.put("statusCode", HttpStatus.OK.value());
            response.put("data", savedConfig);

            return new ResponseEntity<>(response, HttpStatus.OK);
        } else {
            response.put("message", "Transaction  not found");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }
    }

    @PutMapping("/verify")
    public ResponseEntity<Map<String, Object>> verifyMultiple(@RequestBody List<String> rrns) {
        Map<String, Object> response = new HashMap<>();
        List<String> verifiedTransactions = new ArrayList<>();
        List<String> failedTransactions = new ArrayList<>();
        List<String> notFoundTransactions = new ArrayList<>();

        // Fetch all transactions at once with their particulars
        List<TransactionHeader> transactions = transactionHeaderRepo.findByRrnIn(rrns);

        if (transactions.isEmpty()) {
            response.put("message", "No transactions found for provided RRNs");
            response.put("statusCode", HttpStatus.NOT_FOUND.value());
            return new ResponseEntity<>(response, HttpStatus.NOT_FOUND);
        }

        // Process each transaction
        for (TransactionHeader config : transactions) {
            // Check if status is pending_verification
            if (!"pending".equalsIgnoreCase(config.getStatus())) {
                failedTransactions.add(config.getRrn() + " - Not in pending_verification status");
                continue; // Skip to next transaction
            }

            // Validate particulars
            List<TransactionParticular> particulars = config.getParticulars();
            if (particulars == null || particulars.size() != 2) { // Assuming 2 particulars as per previous requirement
                failedTransactions.add(config.getRrn() + " - Must have exactly 2 particulars");
                continue;
            }

            // Validate required fields in each particular
            boolean particularsValid = true;
            for (TransactionParticular particular : particulars) {
                if (particular.getForAcid() == null || particular.getForAcid().trim().isEmpty() ||
                        particular.getAmount() == null ||
                        particular.getTranType() == null || particular.getTranType().trim().isEmpty() ||
                        particular.getNarration() == null || particular.getNarration().trim().isEmpty()) {
                    particularsValid = false;
                    break;
                }
            }

            if (!particularsValid) {
                failedTransactions.add(config.getRrn() + " - Particulars missing required fields (forAcid, amount, tranType, or narration)");
                continue;
            }
            String userEmail;
            try {
                userEmail = ((UserDetails) SecurityContextHolder.getContext().getAuthentication().getPrincipal()).getUsername();
            } catch (Exception e) {
                userEmail = "anonymous";
            }
            // If we get here, transaction is valid for verification
            LocalDate localDate = LocalDate.now();
            Date date = Date.from(localDate.atStartOfDay(ZoneId.systemDefault()).toInstant());


            config.setStatus("verified");
            config.setVerifiedBy(userEmail);
            config.setVerifiedDate(date);
            verifiedTransactions.add(config.getRrn());
        }

        boolean allFailedDueToParticulars = !transactions.isEmpty() &&
                failedTransactions.size() == transactions.size() &&
                failedTransactions.stream().allMatch(failure ->
                        failure.contains("Particulars missing required fields"));

        if (allFailedDueToParticulars) {
            response.put("message", "Transaction(s) incomplete");
            response.put("statusCode", HttpStatus.BAD_REQUEST.value());
            return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
        }

        // Save all updated transactions in one batch
        if (!verifiedTransactions.isEmpty()) {
            transactionHeaderRepo.saveAll(transactions);
        }

        // Check for RRNs that weren't found
        List<String> foundRrns = transactions.stream()
                .map(TransactionHeader::getRrn)
                .collect(Collectors.toList());
        notFoundTransactions = rrns.stream()
                .filter(rrn -> !foundRrns.contains(rrn))
                .collect(Collectors.toList());

        // Build response
        String message = String.format(
                "Verification completed: %d succeeded, %d failed, %d not found",
                verifiedTransactions.size(),
                failedTransactions.size(),
                notFoundTransactions.size()
        );
        response.put("message", message);
        response.put("verifiedTransactions", verifiedTransactions);
        response.put("failedTransactions", failedTransactions);
        response.put("notFoundTransactions", notFoundTransactions);
        response.put("statusCode", HttpStatus.OK.value());

        return new ResponseEntity<>(response,
                failedTransactions.isEmpty() && notFoundTransactions.isEmpty()
                        ? HttpStatus.OK
                        : HttpStatus.PARTIAL_CONTENT);
    }

}
