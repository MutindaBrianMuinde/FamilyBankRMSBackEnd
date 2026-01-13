package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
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
import java.util.stream.Collectors;

@Service
@Slf4j
public class DynamicAnalyticsService {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private DynamicAnalyticsRepository analyticsRepository;

    /**
     * Get GL Maintenance IDs for a module and date
     */
    private List<Long> getGlMaintenanceIds(String reconDate, Long moduleId) {
        String sql = """
            SELECT DISTINCT t.gl_maintenance_id
            FROM transactions t
            INNER JOIN gl_maintenance gm ON t.gl_maintenance_id = gm.id
            WHERE t.recon_date = :reconDate
            AND t.source = 'SOURCE'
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
            AND source = 'SOURCE'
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
                    .findByReconDateAndModuleIdAndStatusAndSource(
                            dateStr, glMaintenanceIds, status, SourceType.SOURCE, pageable);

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

    /**
     * Generate Excel report for specific status
     */
    public byte[] generateExcelReport(Date date, Long moduleId, String status)
            throws Exception {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        String dateStr = sdf.format(date);

        // Get GL Maintenance IDs for this module and date
        List<Long> glMaintenanceIds = getGlMaintenanceIds(dateStr, moduleId);

        if (glMaintenanceIds.isEmpty()) {
            throw new RuntimeException("No data found for the given date and module");
        }

        List<Transactions> transactions = analyticsRepository
                .findByReconDateAndModuleIdAndStatusAndSource(
                        dateStr, glMaintenanceIds, status, SourceType.SOURCE);

        if (transactions.isEmpty()) {
            throw new RuntimeException("No data found for the specified criteria");
        }

        // Determine which columns have data
        Set<String> columnsWithData = determineColumnsWithData(transactions);

        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("Transactions");

        // Create header style
        CellStyle headerStyle = workbook.createCellStyle();
        Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        // Create header row
        Row headerRow = sheet.createRow(0);
        List<String> headers = getHeadersForColumns(columnsWithData);
        for (int i = 0; i < headers.size(); i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers.get(i));
            cell.setCellStyle(headerStyle);
        }

        // Populate data rows
        int rowNum = 1;
        for (Transactions transaction : transactions) {
            Row row = sheet.createRow(rowNum++);
            populateRow(row, transaction, columnsWithData);
        }

        // Auto-size columns
        for (int i = 0; i < headers.size(); i++) {
            sheet.autoSizeColumn(i);
        }

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        workbook.write(outputStream);
        workbook.close();

        return outputStream.toByteArray();
    }

    private Set<String> determineColumnsWithData(List<Transactions> transactions) {
        Set<String> columnsWithData = new HashSet<>();

        // Always include basic columns
        columnsWithData.add("id");
        columnsWithData.add("tranId");
        columnsWithData.add("tranDate");
        columnsWithData.add("totalAmount");
        columnsWithData.add("status");

        for (Transactions t : transactions) {
            if (t.getRrn() != null) columnsWithData.add("rrn");
            if (t.getCustomerAccount() != null) columnsWithData.add("customerAccount");
            if (t.getRefNum() != null) columnsWithData.add("refNum");
            if (t.getTranRemarks() != null) columnsWithData.add("tranRemarks");
            if (t.getTranParticular() != null) columnsWithData.add("tranParticular");
            if (t.getTranType() != null) columnsWithData.add("tranType");
            if (t.getTranAmount() != null) columnsWithData.add("tranAmount");
            if (t.getFeeAmount() != null) columnsWithData.add("feeAmount");
            if (t.getPhoneNumber() != null) columnsWithData.add("phoneNumber");
            if (t.getDescription() != null) columnsWithData.add("description");
            if (t.getExceptionReason() != null) columnsWithData.add("exceptionReason");
        }

        return columnsWithData;
    }

    private List<String> getHeadersForColumns(Set<String> columns) {
        Map<String, String> headerMap = new LinkedHashMap<>();
        headerMap.put("id", "ID");
        headerMap.put("tranId", "Transaction ID");
        headerMap.put("rrn", "RRN");
        headerMap.put("customerAccount", "Customer Account");
        headerMap.put("refNum", "Reference Number");
        headerMap.put("tranDate", "Transaction Date");
        headerMap.put("tranType", "Transaction Type");
        headerMap.put("tranAmount", "Transaction Amount");
        headerMap.put("feeAmount", "Fee Amount");
        headerMap.put("totalAmount", "Total Amount");
        headerMap.put("status", "Status");
        headerMap.put("phoneNumber", "Phone Number");
        headerMap.put("tranRemarks", "Remarks");
        headerMap.put("tranParticular", "Particulars");
        headerMap.put("description", "Description");
        headerMap.put("exceptionReason", "Exception Reason");

        return headerMap.entrySet().stream()
                .filter(e -> columns.contains(e.getKey()))
                .map(Map.Entry::getValue)
                .collect(Collectors.toList());
    }

    private void populateRow(Row row, Transactions transaction, Set<String> columns) {
        int cellNum = 0;

        if (columns.contains("id"))
            row.createCell(cellNum++).setCellValue(transaction.getId());
        if (columns.contains("tranId"))
            row.createCell(cellNum++).setCellValue(transaction.getTranId());
        if (columns.contains("rrn"))
            row.createCell(cellNum++).setCellValue(transaction.getRrn());
        if (columns.contains("customerAccount"))
            row.createCell(cellNum++).setCellValue(transaction.getCustomerAccount());
        if (columns.contains("refNum"))
            row.createCell(cellNum++).setCellValue(transaction.getRefNum());
        if (columns.contains("tranDate") && transaction.getTranDate() != null)
            row.createCell(cellNum++).setCellValue(transaction.getTranDate().toString());
        if (columns.contains("tranType"))
            row.createCell(cellNum++).setCellValue(transaction.getTranType());
        if (columns.contains("tranAmount") && transaction.getTranAmount() != null)
            row.createCell(cellNum++).setCellValue(transaction.getTranAmount().doubleValue());
        if (columns.contains("feeAmount") && transaction.getFeeAmount() != null)
            row.createCell(cellNum++).setCellValue(transaction.getFeeAmount().doubleValue());
        if (columns.contains("totalAmount") && transaction.getTotalAmount() != null)
            row.createCell(cellNum++).setCellValue(transaction.getTotalAmount().doubleValue());
        if (columns.contains("status"))
            row.createCell(cellNum++).setCellValue(transaction.getStatus());
        if (columns.contains("phoneNumber"))
            row.createCell(cellNum++).setCellValue(transaction.getPhoneNumber());
        if (columns.contains("tranRemarks"))
            row.createCell(cellNum++).setCellValue(transaction.getTranRemarks());
        if (columns.contains("tranParticular"))
            row.createCell(cellNum++).setCellValue(transaction.getTranParticular());
        if (columns.contains("description"))
            row.createCell(cellNum++).setCellValue(transaction.getDescription());
        if (columns.contains("exceptionReason"))
            row.createCell(cellNum++).setCellValue(transaction.getExceptionReason());
    }
}