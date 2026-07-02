package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.DynamicAnalyticsService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.DynamicReportService;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.ReportLine;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Fx.Fxclass;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.Fx.FxclassRepo;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.DatesCalculator;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Settlement Service - Uses fully configurable dynamic analytics and reporting.
 */
@Service
@Slf4j
public class SetService {

    @Autowired
    private SetMgtRepo setMgtRepo;

    @Autowired
    private DatesCalculator dateCalculator;

    @Autowired
    private ReconMgtRepo reconMgt;

    @Autowired
    private FxclassRepo fxclassRepo;

    @Autowired
    private DynamicAnalyticsService dynamicAnalyticsService;

    @Autowired
    private DynamicReportService dynamicReportService;

    public SetMgt keepAirtimeReconRecord(@NonNull String type, @NonNull Date reconDate) {
        AtomicReference<SetMgt> response = new AtomicReference<>(new SetMgt());
        setMgtRepo.findByReconDateAndType(reconDate, type).ifPresentOrElse(atmReconMgt -> {
            log.info("Recon Already Exists");
            response.set(atmReconMgt);
        }, () -> {
            SetMgt reconManagement = new SetMgt();
            reconManagement.setReconDate(reconDate);
            reconManagement.setType(type);
            reconManagement.setStatus(false);
            reconManagement.setMatchedRecords(0);
            reconManagement.setExceptionRecords(0);
            reconManagement = setMgtRepo.save(reconManagement);
            response.set(reconManagement);
        });
        return response.get();
    }

    /**
     * Get analytics for a specific date using dynamic configurable queries.
     */
    public EntityResponse<?> getAnalytics(Date date) {
        EntityResponse<Map<String, BigDecimal>> res = new EntityResponse<>();
        try {
            String dateStr = formatDate(date);
            Map<String, BigDecimal> analytics = dynamicAnalyticsService.executeAllQueries(dateStr);
            if (!analytics.isEmpty()) {
                res.setStatusCode(HttpStatus.OK.value());
                res.setEntity(analytics);
                res.setMessage("Analytics retrieved successfully");
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setEntity(null);
                res.setMessage("No analytics data found for date");
            }
        } catch (Exception e) {
            log.error("Error getting analytics: {}", e.getMessage());
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setEntity(null);
            res.setMessage("Error: " + e.getMessage());
        }
        return res;
    }

    /**
     * Get a specific analytics value by its configured query key.
     */
    public EntityResponse<?> getAnalyticsValue(Date date, String queryKey) {
        EntityResponse<BigDecimal> res = new EntityResponse<>();
        try {
            String dateStr = formatDate(date);
            BigDecimal value = dynamicAnalyticsService.getValueByKey(queryKey, dateStr);
            res.setStatusCode(HttpStatus.OK.value());
            res.setEntity(value);
            res.setMessage("Value retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting analytics value: {}", e.getMessage());
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setEntity(null);
            res.setMessage("Error: " + e.getMessage());
        }
        return res;
    }

    /**
     * Generate dynamic report using configurable report lines.
     */
    public EntityResponse<?> getDynamicReport(Date date) {
        EntityResponse<List<ReportLine>> res = new EntityResponse<>();
        try {
            String dateStr = formatDate(date);
            List<ReportLine> report = dynamicReportService.generateReport(dateStr);
            if (!report.isEmpty()) {
                res.setStatusCode(HttpStatus.OK.value());
                res.setEntity(report);
                res.setMessage("Report generated successfully");
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setEntity(null);
                res.setMessage("No report data found for date");
            }
        } catch (Exception e) {
            log.error("Error generating dynamic report: {}", e.getMessage());
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setEntity(null);
            res.setMessage("Error: " + e.getMessage());
        }
        return res;
    }

    /**
     * Generate dynamic report for a specific country.
     */
    public EntityResponse<?> getDynamicReportByCountry(Date date, String countryCode) {
        EntityResponse<List<ReportLine>> res = new EntityResponse<>();
        try {
            String dateStr = formatDate(date);
            List<ReportLine> report = dynamicReportService.generateReportByCountry(countryCode, dateStr);
            if (!report.isEmpty()) {
                res.setStatusCode(HttpStatus.OK.value());
                res.setEntity(report);
                res.setMessage("Report generated successfully for " + countryCode);
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setEntity(null);
                res.setMessage("No report data found for country");
            }
        } catch (Exception e) {
            log.error("Error generating country report: {}", e.getMessage());
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setEntity(null);
            res.setMessage("Error: " + e.getMessage());
        }
        return res;
    }

    /**
     * Generate grouped report by all countries.
     */
    public EntityResponse<?> getGroupedReport(Date date) {
        EntityResponse<Map<String, List<ReportLine>>> res = new EntityResponse<>();
        try {
            String dateStr = formatDate(date);
            Map<String, List<ReportLine>> report = dynamicReportService.generateReportGroupedByCountry(dateStr);
            if (!report.isEmpty()) {
                res.setStatusCode(HttpStatus.OK.value());
                res.setEntity(report);
                res.setMessage("Grouped report generated successfully");
            } else {
                res.setStatusCode(HttpStatus.NOT_FOUND.value());
                res.setEntity(null);
                res.setMessage("No report data found");
            }
        } catch (Exception e) {
            log.error("Error generating grouped report: {}", e.getMessage());
            res.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            res.setEntity(null);
            res.setMessage("Error: " + e.getMessage());
        }
        return res;
    }

    private String formatDate(Date date) {
        LocalDate localDate = date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        return localDate.toString();
    }

    public List<SetMgt> getRecordsByType(String type) {
        return setMgtRepo.findByType(type);
    }

    public ReconMgt keepAirtimeReconRecord1(@NonNull String type, @NonNull Date reconDate) {
        AtomicReference<ReconMgt> response = new AtomicReference<>(new ReconMgt());
        reconMgt.findByReconDateAndType(reconDate, type).ifPresentOrElse(atmReconMgt -> {
            log.info("Recon Already Exists");
            response.set(atmReconMgt);
        }, () -> {
            ReconMgt reconManagement = new ReconMgt();
            reconManagement.setReconDate(reconDate);
            reconManagement.setType(type);
            reconManagement.setStatus(false);
            reconManagement.setMatchedRecords(0);
            reconManagement.setExceptionRecords(0);
            reconManagement.setMgtType("SETTLEMENT");
            reconManagement = reconMgt.save(reconManagement);
            response.set(reconManagement);
        });
        return response.get();
    }

    public Map<String, Object> fetchFinacleDataByStatus(int page, int size, String reconStatus) {
        Map<String, Object> response = new HashMap<>();
        List<SetMgt> products;
        Pageable paging = PageRequest.of(page, size);
        Page<SetMgt> pageTuts = setMgtRepo.getAll(paging, reconStatus.trim());
        products = pageTuts.getContent();
        response.put("data", products);
        response.put("currentPage", pageTuts.getNumber());
        response.put("totalItems", pageTuts.getTotalElements());
        response.put("totalPages", pageTuts.getTotalPages());
        return response;
    }

    public Map<String, Object> fetchFx(int page, int size) {
        Map<String, Object> response = new HashMap<>();
        List<Fxclass> products;
        Pageable paging = PageRequest.of(page, size);
        Page<Fxclass> pageTuts = fxclassRepo.getAll(paging);
        products = pageTuts.getContent();
        response.put("data", products);
        response.put("currentPage", pageTuts.getNumber());
        response.put("totalItems", pageTuts.getTotalElements());
        response.put("totalPages", pageTuts.getTotalPages());
        return response;
    }
}