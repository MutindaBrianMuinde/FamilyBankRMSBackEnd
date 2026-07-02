package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto.GlConfigDto;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

/**
 * Controller for Mastercard Configuration - uses only 3 tables:
 * 1. Countries
 * 2. Report Lines (consolidated with queries)
 * 3. Calculations
 */
@RestController
@RequestMapping("/api/v1/mastercard/config")
@Slf4j
@CrossOrigin(origins = "*")
public class MastercardConfigController {

    @Autowired
    private ConfigurationManagementService configService;

    @Autowired
    private DynamicReportService reportService;

    @Autowired
    private DynamicExcelWriter excelWriter;

    @Autowired
    private DynamicAnalyticsService analyticsService;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    @Autowired
    private McQueryComponentRepository componentRepository;

    @Autowired
    private McQueryTemplateRepository templateRepository;

    @Autowired
    private QueryBuilderService queryBuilderService;

    @Autowired
    private com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    // ===== COUNTRY ENDPOINTS =====

    @PostMapping("/countries")
    public ResponseEntity<EntityResponse<?>> createCountry(@RequestBody Country country) {
        return ResponseEntity.ok(configService.createCountry(country));
    }

    @GetMapping("/countries")
    public ResponseEntity<EntityResponse<?>> getAllCountries() {
        return ResponseEntity.ok(configService.getAllCountries());
    }

    @DeleteMapping("/countries/{code}")
    public ResponseEntity<EntityResponse<?>> deleteCountry(@PathVariable String code) {
        return ResponseEntity.ok(configService.deleteCountry(code));
    }

    // ===== REPORT LINES ENDPOINTS (consolidated - includes queries) =====
    // Note: Use /api/v1/mastercard/query-builder/gl-config for the full guide format with query components

    @PostMapping("/report-lines")
    public ResponseEntity<EntityResponse<?>> createReportLine(@RequestBody GlConfigDto dto) {
        try {
            ReportLineConfig cfg = mapDtoToEntity(dto);
            return ResponseEntity.ok(configService.createReportLine(cfg));
        } catch (Exception e) {
            log.error("Error creating report line: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .statusCode(400).message("Failed to create report line: " + e.getMessage()).build());
        }
    }

    @GetMapping("/report-lines")
    public ResponseEntity<EntityResponse<?>> getAllReportLines() {
        return ResponseEntity.ok(configService.getAllReportLines());
    }

    @GetMapping("/report-lines/country/{countryCode}")
    public ResponseEntity<EntityResponse<?>> getReportLinesByCountry(@PathVariable String countryCode) {
        return ResponseEntity.ok(configService.getReportLinesByCountry(countryCode));
    }

    @GetMapping("/report-lines/group/{groupName}")
    public ResponseEntity<EntityResponse<?>> getReportLinesByGroup(@PathVariable String groupName) {
        return ResponseEntity.ok(configService.getReportLinesByGroupName(groupName));
    }

    @PutMapping("/report-lines/{id}")
    public ResponseEntity<EntityResponse<?>> updateReportLine(
            @PathVariable Long id, @RequestBody GlConfigDto dto) {
        try {
            java.util.Optional<ReportLineConfig> opt = reportLineConfigRepository.findById(id);
            if (opt.isEmpty()) return ResponseEntity.notFound().build();
            ReportLineConfig existing = opt.get();
            applyDtoToEntity(existing, dto);
            return ResponseEntity.ok(configService.updateReportLine(id, existing));
        } catch (Exception e) {
            log.error("Error updating report line: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .statusCode(400).message("Failed to update report line: " + e.getMessage()).build());
        }
    }

    @DeleteMapping("/report-lines/{id}")
    public ResponseEntity<EntityResponse<?>> deleteReportLine(@PathVariable Long id) {
        return ResponseEntity.ok(configService.deleteReportLine(id));
    }

    // ===== CALCULATION ENDPOINTS =====

    @PostMapping("/calculations")
    public ResponseEntity<EntityResponse<?>> createCalculation(@RequestBody CalculationConfig config) {
        return ResponseEntity.ok(configService.createCalculation(config));
    }

    @GetMapping("/calculations")
    public ResponseEntity<EntityResponse<?>> getAllCalculations() {
        return ResponseEntity.ok(configService.getAllCalculations());
    }

    @DeleteMapping("/calculations/{id}")
    public ResponseEntity<EntityResponse<?>> deleteCalculation(@PathVariable Long id) {
        return ResponseEntity.ok(configService.deleteCalculation(id));
    }

    // ===== REPORT GENERATION ENDPOINTS =====

    @GetMapping("/report/generate/{date}")
    public ResponseEntity<List<ReportLine>> generateReport(@PathVariable String date) {
        List<ReportLine> report = reportService.generateReport(date);
        return ResponseEntity.ok(report);
    }

    @GetMapping("/report/generate/{countryCode}/{date}")
    public ResponseEntity<List<ReportLine>> generateReportByCountry(
            @PathVariable String countryCode, @PathVariable String date) {
        List<ReportLine> report = reportService.generateReportByCountry(countryCode, date);
        return ResponseEntity.ok(report);
    }

    @GetMapping("/report/grouped/{date}")
    public ResponseEntity<Map<String, List<ReportLine>>> generateGroupedReport(@PathVariable String date) {
        Map<String, List<ReportLine>> report = reportService.generateReportGroupedByCountry(date);
        return ResponseEntity.ok(report);
    }

    @GetMapping("/report/excel/{date}")
    public ResponseEntity<InputStreamResource> downloadPostingFile(@PathVariable String date) {
        try {
            ByteArrayInputStream stream = excelWriter.generatePostingFile(date);
            HttpHeaders headers = new HttpHeaders();
            headers.add("Content-Disposition", "attachment; filename=mastercard_posting_" + date + ".xlsx");

            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .body(new InputStreamResource(stream));
        } catch (Exception e) {
            log.error("Error generating posting file: {}", e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/report/excel/countries/{date}")
    public ResponseEntity<InputStreamResource> downloadCountryPostingFiles(@PathVariable String date) {
        try {
            ByteArrayInputStream stream = excelWriter.generateCountryPostingZip(date);
            HttpHeaders headers = new HttpHeaders();
            headers.add("Content-Disposition", "attachment; filename=mastercard_country_postings_" + date + ".zip");

            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.parseMediaType("application/zip"))
                    .body(new InputStreamResource(stream));
        } catch (Exception e) {
            log.error("Error generating country posting files: {}", e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    // ===== ANALYTICS ENDPOINTS =====

    @GetMapping("/analytics/execute/{date}")
    public ResponseEntity<Map<String, java.math.BigDecimal>> executeAllQueries(@PathVariable String date) {
        Map<String, java.math.BigDecimal> results = analyticsService.executeAllQueries(date);
        return ResponseEntity.ok(results);
    }

    @GetMapping("/analytics/{lineCode}/{date}")
    public ResponseEntity<java.math.BigDecimal> executeQuery(
            @PathVariable String lineCode, @PathVariable String date) {
        java.math.BigDecimal result = analyticsService.getValueByKey(lineCode, date);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/analytics/calculation/{calculationKey}/{date}")
    public ResponseEntity<java.math.BigDecimal> executeCalculation(
            @PathVariable String calculationKey, @PathVariable String date) {
        java.math.BigDecimal result = analyticsService.executeCalculation(calculationKey, date);
        return ResponseEntity.ok(result);
    }

    // ===== MAPPING HELPERS =====

    private ReportLineConfig mapDtoToEntity(GlConfigDto dto) {
        ReportLineConfig cfg = new ReportLineConfig();
        cfg.setLineCode(dto.getLineCode() != null ? dto.getLineCode() : "GL_" + System.currentTimeMillis());
        cfg.setDisplayName(dto.getDisplayName());
        cfg.setGlNumber(dto.getGlNumber());
        cfg.setCountryCode(dto.getCountryCode());
        cfg.setPostingGl(dto.getPostingGl());
        cfg.setGroupName(dto.getGroupName());
        cfg.setDisplayOrder(dto.getDisplayOrder());
        cfg.setShowInReport(dto.getShowInReport() != null ? dto.getShowInReport() : true);
        cfg.setActive(dto.getActive() != null ? dto.getActive() : true);

        // Set currency flags and codes
        cfg.setHasLocalCurrency(Boolean.TRUE.equals(dto.getHasLocalCurrency()));
        cfg.setHasInternationalCurrency(Boolean.TRUE.equals(dto.getHasInternationalCurrency()));
        cfg.setLocalCurrencyCode(dto.getLocalCurrencyCode());
        cfg.setInternationalCurrencyCode(dto.getInternationalCurrencyCode());

        // Set main currency code
        if (Boolean.TRUE.equals(dto.getHasInternationalCurrency()) && dto.getInternationalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getInternationalCurrencyCode());
        } else if (Boolean.TRUE.equals(dto.getHasLocalCurrency()) && dto.getLocalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getLocalCurrencyCode());
        }

        if (dto.getPostingNarrationPrefix() != null) {
            cfg.setPostingNarrationPattern(dto.getPostingNarrationPrefix() + " {DATE}");
        }

        if (dto.getEntryType() != null) {
            try { cfg.setEntryType(ReportLineConfig.EntryType.valueOf(dto.getEntryType())); } catch (Exception ignored) {}
        }
        if (dto.getLineType() != null) {
            try { cfg.setLineType(ReportLineConfig.ReportLineType.valueOf(dto.getLineType())); } catch (Exception ignored) {}
        }

        cfg.setCalculateRate(Boolean.TRUE.equals(dto.getCalculateRate()));

        // Build templates from query components if provided
        if (dto.getInternationalCurrencyQueries() != null && !dto.getInternationalCurrencyQueries().isEmpty()) {
            McQueryTemplate intlTemplate = queryBuilderService.buildAndSaveTemplateFromComponents(
                    dto.getInternationalCurrencyQueries(), cfg.getLineCode(), "INT", componentRepository, templateRepository, objectMapper);
            if (intlTemplate != null) {
                cfg.setQueryTemplate(intlTemplate);
                cfg.setSqlQuery(intlTemplate.getGeneratedSql());
            }
        }

        if (dto.getLocalCurrencyQueries() != null && !dto.getLocalCurrencyQueries().isEmpty()) {
            log.info("Building LOCAL template for {} with {} queries", cfg.getLineCode(), dto.getLocalCurrencyQueries().size());
            McQueryTemplate localTemplate = queryBuilderService.buildAndSaveTemplateFromComponents(
                    dto.getLocalCurrencyQueries(), cfg.getLineCode(), "LOCAL", componentRepository, templateRepository, objectMapper);
            if (localTemplate != null) {
                log.info("LOCAL template built successfully. Generated SQL: {}", localTemplate.getGeneratedSql());
                cfg.setLocalQueryTemplate(localTemplate);
                cfg.setLocalAmountSql(localTemplate.getGeneratedSql());
            } else {
                log.warn("LOCAL template was NULL for {}", cfg.getLineCode());
            }
        }

        log.info("Final config for {}: sqlQuery={}, localAmountSql={}",
                 cfg.getLineCode(), cfg.getSqlQuery(), cfg.getLocalAmountSql());

        return cfg;
    }

    private void applyDtoToEntity(ReportLineConfig cfg, GlConfigDto dto) {
        if (dto.getLineCode() != null) cfg.setLineCode(dto.getLineCode());
        if (dto.getDisplayName() != null) cfg.setDisplayName(dto.getDisplayName());
        if (dto.getGlNumber() != null) cfg.setGlNumber(dto.getGlNumber());
        if (dto.getCountryCode() != null) cfg.setCountryCode(dto.getCountryCode());
        if (dto.getPostingGl() != null) cfg.setPostingGl(dto.getPostingGl());
        if (dto.getGroupName() != null) cfg.setGroupName(dto.getGroupName());
        if (dto.getDisplayOrder() != null) cfg.setDisplayOrder(dto.getDisplayOrder());
        if (dto.getShowInReport() != null) cfg.setShowInReport(dto.getShowInReport());
        if (dto.getActive() != null) cfg.setActive(dto.getActive());

        if (dto.getHasLocalCurrency() != null) cfg.setHasLocalCurrency(dto.getHasLocalCurrency());
        if (dto.getHasInternationalCurrency() != null) cfg.setHasInternationalCurrency(dto.getHasInternationalCurrency());
        if (dto.getLocalCurrencyCode() != null) cfg.setLocalCurrencyCode(dto.getLocalCurrencyCode());
        if (dto.getInternationalCurrencyCode() != null) cfg.setInternationalCurrencyCode(dto.getInternationalCurrencyCode());

        if (Boolean.TRUE.equals(dto.getHasInternationalCurrency()) && dto.getInternationalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getInternationalCurrencyCode());
        } else if (Boolean.TRUE.equals(dto.getHasLocalCurrency()) && dto.getLocalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getLocalCurrencyCode());
        }

        if (dto.getPostingNarrationPrefix() != null) {
            cfg.setPostingNarrationPattern(dto.getPostingNarrationPrefix() + " {DATE}");
        }

        if (dto.getEntryType() != null) {
            try { cfg.setEntryType(ReportLineConfig.EntryType.valueOf(dto.getEntryType())); } catch (Exception ignored) {}
        }
        if (dto.getLineType() != null) {
            try { cfg.setLineType(ReportLineConfig.ReportLineType.valueOf(dto.getLineType())); } catch (Exception ignored) {}
        }

        if (dto.getCalculateRate() != null) cfg.setCalculateRate(dto.getCalculateRate());

        // Rebuild templates if query components are provided
        if (dto.getInternationalCurrencyQueries() != null && !dto.getInternationalCurrencyQueries().isEmpty()) {
            McQueryTemplate intlTemplate = queryBuilderService.buildAndSaveTemplateFromComponents(
                    dto.getInternationalCurrencyQueries(), cfg.getLineCode(), "INT", componentRepository, templateRepository, objectMapper);
            if (intlTemplate != null) {
                cfg.setQueryTemplate(intlTemplate);
                cfg.setSqlQuery(intlTemplate.getGeneratedSql());
            }
        }

        if (dto.getLocalCurrencyQueries() != null && !dto.getLocalCurrencyQueries().isEmpty()) {
            McQueryTemplate localTemplate = queryBuilderService.buildAndSaveTemplateFromComponents(
                    dto.getLocalCurrencyQueries(), cfg.getLineCode(), "LOCAL", componentRepository, templateRepository, objectMapper);
            if (localTemplate != null) {
                cfg.setLocalQueryTemplate(localTemplate);
                cfg.setLocalAmountSql(localTemplate.getGeneratedSql());
            }
        }
    }
}
