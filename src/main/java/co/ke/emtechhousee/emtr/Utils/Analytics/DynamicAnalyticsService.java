package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Utils.CONSTANTS;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
public class DynamicAnalyticsService {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private DynamicAnalyticsRepository analyticsRepository;

    @Autowired
    private GlMaintenanceRepository glMaintenanceRepository;

    /**
     * Get GL Maintenance IDs for a module and date
     */
    private List<Long> getGlMaintenanceIds(String reconDate, Long moduleId) {
        String sql = """
            SELECT DISTINCT t.gl_maintenance_id
            FROM transactions t
            INNER JOIN gl_maintenance gm ON t.gl_maintenance_id = gm.id
            WHERE t.recon_date = :reconDate
            AND gm.module_type_id = :moduleId
            """;

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("reconDate", reconDate);
        query.setParameter("moduleId", moduleId);

        List<Number> results = query.getResultList();
        return results.stream()
                .map(Number::longValue)
                .collect(Collectors.toList());
    }

    /**
     * Get dynamic analytics summary with counts, totals, and percentages
     */
    public EntityResponse getAnalyticsSummary(Date date, Long moduleId) {
        EntityResponse response = new EntityResponse();
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            String dateStr = sdf.format(date);

            // Get GL Maintenance IDs for this module and date
            List<Long> glMaintenanceIds = getGlMaintenanceIds(dateStr, moduleId);

            if (glMaintenanceIds.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("No data found for the given date and module");
                return response;
            }

            List<Map<String, Object>> summaryList = new ArrayList<>();

            for (Long glMaintenanceId : glMaintenanceIds) {
                Map<String, Object> summary = calculateSummary(dateStr, glMaintenanceId);
                summaryList.add(summary);
            }

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(summaryList);
            response.setMessage("Analytics summary retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting analytics summary: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    private Map<String, Object> calculateSummary(String reconDate, Long glMaintenanceId) {
        // Get GL Maintenance details
        String glSql = """
            SELECT gl_name, gl_number 
            FROM gl_maintenance 
            WHERE id = :glMaintenanceId
            """;
        Query glQuery = entityManager.createNativeQuery(glSql);
        glQuery.setParameter("glMaintenanceId", glMaintenanceId);
        Object[] glResult = (Object[]) glQuery.getSingleResult();

        String sql = """
            SELECT 
                status,
                COUNT(*) as count,
                COALESCE(SUM(tran_amount), 0) as tran_amount
            FROM transactions
            WHERE recon_date = :reconDate
            AND gl_maintenance_id = :glMaintenanceId
            AND status IS NOT NULL
            GROUP BY status
            """;

        Query query = entityManager.createNativeQuery(sql);
        query.setParameter("reconDate", reconDate);
        query.setParameter("glMaintenanceId", glMaintenanceId);

        List<Object[]> results = query.getResultList();

        Map<String, Object> summary = new HashMap<>();
        summary.put("glMaintenanceId", glMaintenanceId);
        summary.put("glName", glResult[0]);
        summary.put("glNumber", glResult[1]);
        summary.put("reconDate", reconDate);

        long totalCount = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;

        Map<String, Map<String, Object>> statusDetails = new HashMap<>();

        for (Object[] row : results) {
            String status = (String) row[0];
            Long count = ((Number) row[1]).longValue();
            BigDecimal amount = new BigDecimal(row[2].toString());

            totalCount += count;
            totalAmount = totalAmount.add(amount);

            Map<String, Object> statusData = new HashMap<>();
            statusData.put("count", count);
            statusData.put("amount", amount);
            statusDetails.put(status, statusData);
        }

        summary.put("totalCount", totalCount);
        summary.put("totalAmount", totalAmount);

        // Calculate percentages based on transaction count
        Map<String, Map<String, Object>> statusSummary = new HashMap<>();
        for (Map.Entry<String, Map<String, Object>> entry : statusDetails.entrySet()) {
            String status = entry.getKey();
            Map<String, Object> data = entry.getValue();
            Long count = (Long) data.get("count");
            BigDecimal amount = (BigDecimal) data.get("amount");

            Map<String, Object> statusInfo = new HashMap<>();
            statusInfo.put("count", count);
            statusInfo.put("amount", amount);


            // Percentage is based on transaction count
            if (totalCount > 0) {
                double percentage = (count * 100.0) / totalCount;
                statusInfo.put("percentage",
                        BigDecimal.valueOf(percentage).setScale(2, RoundingMode.HALF_UP) + "%");
            } else {
                statusInfo.put("percentage", "0%");
            }

            statusSummary.put(status, statusInfo);
        }

        summary.put("statusBreakdown", statusSummary);
        summary.put("distinctStatuses", statusDetails.keySet());

        return summary;
    }

    /**
     * Get paginated transactions by status
     */
    public EntityResponse getTransactionsByStatus(Date date, Long moduleId,
                                                  String status, Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            String dateStr = sdf.format(date);

            // Get GL Maintenance IDs for this module and date
            List<Long> glMaintenanceIds = getGlMaintenanceIds(dateStr, moduleId);

            if (glMaintenanceIds.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("No data found for the given date and module");
                return response;
            }

            Page<Transactions> transactions = analyticsRepository
                    .findByReconDateAndModuleIdAndStatus(
                            dateStr, glMaintenanceIds, status, pageable);

            // Convert to DTOs to avoid lazy loading issues
            List<TransactionDTO> dtoList = transactions.getContent().stream()
                    .map(this::convertToDTO)
                    .collect(Collectors.toList());

            Map<String, Object> result = new HashMap<>();
            result.put("content", dtoList);
            result.put("totalElements", transactions.getTotalElements());
            result.put("totalPages", transactions.getTotalPages());
            result.put("currentPage", transactions.getNumber());
            result.put("size", transactions.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Transactions retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    /**
     * Get paginated transactions by status and source
     */
    public EntityResponse getTransactionsByStatusAndSource(Date date, Long moduleId, String status, SourceType sourceType, Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            String dateStr = sdf.format(date);

            // Get GL Maintenance IDs for this module and date
            List<Long> glMaintenanceIds = getGlMaintenanceIds(dateStr, moduleId);

            if (glMaintenanceIds.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("No data found for the given date and module");
                return response;
            }

            Page<Transactions> transactions = analyticsRepository.findByReconDateAndModuleIdAndStatusAndSource(dateStr, glMaintenanceIds, status, sourceType, pageable);

            // Convert to DTOs to avoid lazy loading issues
            List<TransactionDTO> dtoList = transactions.getContent().stream()
                    .map(this::convertToDTO)
                    .collect(Collectors.toList());

            Map<String, Object> result = new HashMap<>();
            result.put("content", dtoList);
            result.put("totalElements", transactions.getTotalElements());
            result.put("totalPages", transactions.getTotalPages());
            result.put("currentPage", transactions.getNumber());
            result.put("size", transactions.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Transactions retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    /**
     * Convert Transaction entity to DTO to avoid lazy loading issues
     */
    private TransactionDTO convertToDTO(Transactions transaction) {
        return TransactionDTO.builder()
                .id(transaction.getId())
                .rrn(transaction.getRrn())
                .solId(transaction.getSolId())
                .customerAccount(transaction.getCustomerAccount())
                .tranId(transaction.getTranId())
                .branch(transaction.getBranch())
                .tranDate(transaction.getTranDate())
                .valueDate(transaction.getValueDate())
                .commissionAmount(transaction.getCommissionAmount())
                .fxAmount(transaction.getFxAmount())
                .agentCode(transaction.getAgentCode())
                .refNum(transaction.getRefNum())
                .tranRemarks(transaction.getTranRemarks())
                .tranParticular(transaction.getTranParticular())
                .tranParticular2(transaction.getTranParticular2())
                .tranType(transaction.getTranType())
                .tranAmount(transaction.getTranAmount())
                .totalAmount(transaction.getTotalAmount())
                .feeAmount(transaction.getFeeAmount())
                .refCurrency(transaction.getRefCurrency())
                .accountCurrency(transaction.getAccountCurrency())
                .transactionCurrency(transaction.getTransactionCurrency())
                .rate(transaction.getRate())
                .channel(transaction.getChannel())
                .invoiceId(transaction.getInvoiceId())
                .consumerId(transaction.getConsumerId())
                .tranEventCode(transaction.getTranEventCode())
                .paymentTrackingId(transaction.getPaymentTrackingId())
                .tranStatus(transaction.getTranStatus())
                .statementAccount(transaction.getStatementAccount())
                .glAccount(transaction.getGlAccount())
                .phoneNumber(transaction.getPhoneNumber())
                .cardNumber(transaction.getCardNumber())
                .reconDate(transaction.getReconDate())
                .matchDate(transaction.getMatchDate())
                .processedDate(transaction.getProcessedDate())
                .source(transaction.getSource() != null ? transaction.getSource().toString() : null)
                .status(transaction.getStatus())
                .isVerified(transaction.getIsVerified())
                .description(transaction.getDescription())
                .exceptionReason(transaction.getExceptionReason())
                .glMaintenanceId(transaction.getGlMaintenance() != null ? transaction.getGlMaintenance().getId() : null)
                .glName(transaction.getGlMaintenance() != null ? transaction.getGlMaintenance().getGlName() : null)
                .glNumber(transaction.getGlMaintenance() != null ? transaction.getGlMaintenance().getGlNumber() : null)
                .createdAt(transaction.getCreatedAt())
                .updatedAt(transaction.getUpdatedAt())
                .createdBy(transaction.getCreatedBy())
                .updatedBy(transaction.getUpdatedBy())
                .ageInDays(transaction.getAgeInDays())
                .build();
    }


    public byte[] generateExcelReport(Date date, Long moduleId, String status)
            throws Exception {

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        String dateStr = sdf.format(date);

        List<Long> glMaintenanceIds = getGlMaintenanceIds(dateStr, moduleId);

        if (glMaintenanceIds.isEmpty()) {
            throw new RuntimeException("No data found for the given date and module");
        }

        boolean allStatuses = "*".equals(status) || "all".equalsIgnoreCase(status);

        List<Transactions> transactions;

        if (allStatuses) {
            transactions = analyticsRepository
                    .findByReconDateAndModuleId(dateStr, glMaintenanceIds);
        } else {
            transactions = analyticsRepository
                    .findByReconDateAndModuleIdAndStatus(
                            dateStr, glMaintenanceIds, status);
        }

        if (transactions == null || transactions.isEmpty()) {
            throw new RuntimeException("No data found for the specified criteria");
        }

        boolean includeAge = CONSTANTS.EXCEPTION.equalsIgnoreCase(status);

        Workbook workbook = new XSSFWorkbook();

        CellStyle headerStyle = workbook.createCellStyle();
        Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        List<Transactions> sourceTransactions = transactions.stream()
                .filter(t -> t.getSource() != null
                        && "SOURCE".equalsIgnoreCase(t.getSource().name()))
                .toList();

        List<Transactions> destinationTransactions = transactions.stream()
                .filter(t -> t.getSource() != null
                        && "DESTINATION".equalsIgnoreCase(t.getSource().name()))
                .toList();

        if (!sourceTransactions.isEmpty()) {

            Sheet sourceSheet = workbook.createSheet("Source");

            List<String> sourceColumns =
                    determineColumnsWithData(sourceTransactions, includeAge);

            Row sourceHeader = sourceSheet.createRow(0);
            createHeader(sourceHeader, headerStyle, sourceColumns);

            int rowNum = 1;
            for (Transactions t : sourceTransactions) {
                Row row = sourceSheet.createRow(rowNum++);
                populateRow(row, t, sourceColumns);
                adjustColumnWidths(sourceSheet, sourceColumns);

            }
        }

        if (!destinationTransactions.isEmpty()) {

            Sheet destinationSheet = workbook.createSheet("Destination");

            List<String> destinationColumns =
                    determineColumnsWithData(destinationTransactions, includeAge);

            Row destinationHeader = destinationSheet.createRow(0);
            createHeader(destinationHeader, headerStyle, destinationColumns);

            int rowNum = 1;
            for (Transactions t : destinationTransactions) {
                Row row = destinationSheet.createRow(rowNum++);
                populateRow(row, t, destinationColumns);
                adjustColumnWidths(destinationSheet, destinationColumns);

            }
        }

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        workbook.write(outputStream);
        workbook.close();

        return outputStream.toByteArray();
    }

    private void adjustColumnWidths(Sheet sheet, List<String> columns) {

        int defaultWidth = 15 * 256;

        for (int i = 0; i < columns.size(); i++) {
            sheet.setColumnWidth(i, defaultWidth);

            String col = columns.get(i);

            // Make long-text columns bigger
            if ("tranParticular".equals(col)) {
                sheet.setColumnWidth(i, 50 * 256); // very wide
            } else if ("tranRemarks".equals(col)) {
                sheet.setColumnWidth(i, 30 * 256);
            }
        }
    }



    private void createHeader(Row headerRow, CellStyle style, List<String> columns) {
        for (int i = 0; i < columns.size(); i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(COLUMN_HEADERS.get(columns.get(i)));
            cell.setCellStyle(style);
        }
    }


    private List<String> determineColumnsWithData(List<Transactions> transactions, boolean includeAge) {
        List<String> columns = new ArrayList<>();

        for (String key : COLUMN_HEADERS.keySet()) {
            if ("ageInDays".equals(key)) {
                if (includeAge) columns.add(key);
                continue;
            }

            boolean hasData = transactions.stream().anyMatch(t -> switch (key) {
                case "tranId" -> t.getTranId() != null;
                case "rrn" -> t.getRrn() != null;
                case "customerAccount" -> t.getCustomerAccount() != null;
                case "refNum" -> t.getRefNum() != null;
                case "tranDate" -> t.getTranDate() != null;
                case "tranType" -> t.getTranType() != null;
                case "tranAmount" -> t.getTranAmount() != null;
                case "feeAmount" -> t.getFeeAmount() != null;
                case "totalAmount" -> t.getTotalAmount() != null;
                case "status" -> t.getStatus() != null;
                case "phoneNumber" -> t.getPhoneNumber() != null;
                case "tranRemarks" -> t.getTranRemarks() != null;
                case "tranParticular" -> t.getTranParticular() != null;
                case "description" -> t.getDescription() != null;
                case "exceptionReason" -> t.getExceptionReason() != null;
                case "source" -> t.getSource() != null;
                default -> false;
            });


            if (hasData) {
                columns.add(key);
            }
        }
        return columns;
    }
    private static final Map<String, String> COLUMN_HEADERS = new LinkedHashMap<>();

    static {
        COLUMN_HEADERS.put("tranId", "Transaction ID");
        COLUMN_HEADERS.put("rrn", "RRN");
        COLUMN_HEADERS.put("customerAccount", "Customer Account");
        COLUMN_HEADERS.put("refNum", "Reference Number");
        COLUMN_HEADERS.put("tranDate", "Transaction Date");
        COLUMN_HEADERS.put("tranType", "Transaction Type");
        COLUMN_HEADERS.put("tranAmount", "Transaction Amount");
        COLUMN_HEADERS.put("feeAmount", "Fee Amount");
        COLUMN_HEADERS.put("totalAmount", "Total Amount");
        COLUMN_HEADERS.put("status", "Status");
        COLUMN_HEADERS.put("phoneNumber", "Phone Number");
        COLUMN_HEADERS.put("tranRemarks", "Remarks");
        COLUMN_HEADERS.put("tranParticular", "Particulars");
        COLUMN_HEADERS.put("description", "Description");
        COLUMN_HEADERS.put("exceptionReason", "Exception Reason");
        COLUMN_HEADERS.put("ageInDays", "Age (Days)");
        COLUMN_HEADERS.put("source", "Source");

    }




    private void populateRow(Row row, Transactions t, List<String> columns) {
        for (int i = 0; i < columns.size(); i++) {
            Cell cell = row.createCell(i);
            switch (columns.get(i)) {
                case "tranId" -> cell.setCellValue(t.getTranId());
                case "rrn" -> cell.setCellValue(t.getRrn());
                case "customerAccount" -> cell.setCellValue(t.getCustomerAccount());
                case "refNum" -> cell.setCellValue(t.getRefNum());
                case "tranDate" -> {
                    if (t.getTranDate() != null) {
                        CellStyle dateStyle = row.getSheet().getWorkbook().createCellStyle();
                        CreationHelper createHelper = row.getSheet().getWorkbook().getCreationHelper();
                        dateStyle.setDataFormat(createHelper.createDataFormat().getFormat("yyyy-MM-dd"));
                        cell.setCellStyle(dateStyle);
                        cell.setCellValue(t.getTranDate());
                    }
                }
                case "tranType" -> cell.setCellValue(t.getTranType());
                case "tranAmount" -> cell.setCellValue(t.getTranAmount() != null ? t.getTranAmount().doubleValue() : 0);
                case "feeAmount" -> cell.setCellValue(t.getFeeAmount() != null ? t.getFeeAmount().doubleValue() : 0);
                case "totalAmount" -> cell.setCellValue(t.getTotalAmount() != null ? t.getTotalAmount().doubleValue() : 0);
                case "status" -> cell.setCellValue(t.getStatus());
                case "phoneNumber" -> cell.setCellValue(t.getPhoneNumber());
                case "tranRemarks" -> cell.setCellValue(t.getTranRemarks());
                case "tranParticular" -> cell.setCellValue(t.getTranParticular());
                case "description" -> cell.setCellValue(t.getDescription());
                case "exceptionReason" -> cell.setCellValue(t.getExceptionReason());
                case "ageInDays" -> cell.setCellValue(t.getAgeInDays());
                case "source" -> cell.setCellValue(
                        t.getSource() != null ? t.getSource().name() : ""
                );


            }
        }
    }



    public EntityResponse<?> searchTransactions(Date reconDate, Long moduleId, String status, SourceType source, String search, Pageable pageable) {

        String formattedDate = new SimpleDateFormat("yyyy-MM-dd").format(reconDate);
        List<Long> glMaintenanceIds = getGlMaintenanceIdsByModuleId(moduleId);

        Page<Transactions> page = analyticsRepository.searchByReconDateAndModuleIdAndStatusAndSource(formattedDate, glMaintenanceIds,
                status, source, search, pageable);

        List<TransactionDTO> dtoList = page.getContent().stream()
                .map(this::convertToDTO)
                .collect(Collectors.toList());

        Map<String, Object> payload = new HashMap<>();
        payload.put("content", dtoList);
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems", page.getTotalElements());
        payload.put("totalPages", page.getTotalPages());

        EntityResponse<Object> response = new EntityResponse<>();
        response.setStatusCode(HttpStatus.OK.value());
        response.setMessage(dtoList.isEmpty()
                ? "No transactions found."
                : "Transactions fetched successfully.");
        response.setEntity(payload);
        response.setReconDate(reconDate);

        return response;
    }


    public List<Long> getGlMaintenanceIdsByModuleId(Long moduleId) {
        List<Long> ids = glMaintenanceRepository.findActiveReconciliationGlIdsManagedUnderModuleType(moduleId);
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("No GL Maintenance records found for moduleId: " + moduleId);
        }
        return ids;
    }



}