package co.ke.emtechhousee.emtr.Summary.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationMovement;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationTracker;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationMovementRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Reports.SummaryExcelStyles;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Summary.Models.SummaryConfig;
import co.ke.emtechhousee.emtr.Summary.Repository.SummaryConfigRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.springframework.beans.BeanUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.RegionUtil;
import org.apache.poi.ss.util.CellReference;
import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.core.type.TypeReference;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.objecthunter.exp4j.Expression;
import net.objecthunter.exp4j.ExpressionBuilder;

@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryService {
    private static final int SUMMARY_AMOUNT_COLUMN = 4;
    private static final double SUMMARY_EPSILON = 1e-9;
    private static final int SUMMARY_STREAMING_ROW_WINDOW = 1000;
    private static final int SUMMARY_DATE_COLUMN_WIDTH = 12 * 256;
    private static final int SUMMARY_AMOUNT_COLUMN_WIDTH = 18 * 256;
    private static final int SUMMARY_TEXT_COLUMN_WIDTH = 24 * 256;
    private static final int SUMMARY_LONG_TEXT_COLUMN_WIDTH = 42 * 256;
    private static final int SUMMARY_NARRATIVE_COLUMN_WIDTH = 48 * 256;
    private static final int SUMMARY_DEFAULT_COLUMN_WIDTH = 18 * 256;
    private static final int SUMMARY_LABEL_COLUMN_WIDTH = 46 * 256;
    private static final int SUMMARY_GL_NUMBER_COLUMN_WIDTH = 16 * 256;
    private static final int SUMMARY_GL_NAME_COLUMN_WIDTH = 32 * 256;
    private static final Map<String, Field> TRANSACTION_FIELD_LOOKUP = buildTransactionFieldLookup();
    private static final List<StatusDisplayColumn> DEFAULT_STATUS_COLUMNS = List.of(
            new StatusDisplayColumn("reconDate", "Date", "field", ""),
            new StatusDisplayColumn("rrn", "Ref No", "field", ""),
            new StatusDisplayColumn("tranParticular", "Narration", "field", ""),
            new StatusDisplayColumn("tranAmount", "Amount", "field", ""),
            new StatusDisplayColumn("aging", "Aging", "field", "")
    );

    private final GlMaintenanceRepository glMaintenanceRepo;
    private final SummaryConfigRepository summaryConfigRepository;
    private final ObjectMapper objectMapper;
    private final GLBalanceRepository glBalanceRepository;
    private final FileConfigRepository fileConfigRepository;
    private final TransactionsRepository transactionsRepository;
    private final CreditAmortizationMovementRepository creditAmortizationMovementRepository;
    private final CreditAmortizationTrackerRepository creditAmortizationTrackerRepository;
    private final ChargeIdentifierRepository chargeIdentifierRepository;
    private final ReconBranchesRepository reconBranchesRepository;
    private final AuditTrailProvider audit;
    private final ThreadLocal<Map<TemplateSourceCacheKey, TemplateSourceCacheEntry>> templateSourceCache = ThreadLocal.withInitial(HashMap::new);
    private final ThreadLocal<BranchRenderContext> requestedBranchFilter = new ThreadLocal<>();
    

    /** Export-scoped cache for status transaction fetches — branch-split rendering */
    private final ThreadLocal<Map<StatusTransactionsCacheKey, List<Transactions>>> statusTransactionsCache = ThreadLocal.withInitial(HashMap::new);

    private record StatusTransactionsCacheKey(
            String status,
            Long glId,
            Date reconDate,
            SourceType sourceType,
            Long sessionId,
            boolean includePending,
            String creditDebit,
            boolean outstandingOnly
    ) {}

    /** One configured calculation row for the lightweight summary preview */
    public record SummaryPreviewRow(String label, Map<String, Double> valuesByGl) {}

    public byte[] generateSummaryExcel(Date reconDate, Long moduleId, String moduleName, Long sessionId, String branchCode) throws Exception {
        return generateSummaryExcel(reconDate, moduleId, moduleName, sessionId, branchCode, null);
    }


    public byte[] generateSummaryExcel(Date reconDate, Long moduleId, String moduleName, Long sessionId, String branchCode, Date startDate) throws Exception {
        SXSSFWorkbook workbook = null;
        try {
            setRequestedBranchFilter(moduleId, branchCode);
            String requestedBranchMode = resolveRequestedBranchMode(branchCode);
            Optional<SummaryConfig> configOpt = findSummaryConfigByScope(moduleId, "GENERAL", requestedBranchMode)
                .or(() -> "PER_BRANCH".equals(requestedBranchMode)
                        ? findSummaryConfigByScope(moduleId, "GENERAL", "ACCUMULATED")
                        : Optional.empty())
                .or(() -> summaryConfigRepository.findByModuleTypeId(moduleId));

        String branchNameHeaderLabel = null;
        if (requestedBranchMode.equals("PER_BRANCH")) {
            ReconBranches reconBranch = reconBranchesRepository.findByBranchCode(branchCode)
                    .orElseThrow(() -> new RuntimeException("Branch not found for code: " + branchCode));

            branchNameHeaderLabel = reconBranch.getName();
        }
        List<GlMaintenance> activeGls = glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId);
        String computationTreeJson = configOpt.map(SummaryConfig::getSummaryComputationTree).orElse(null);
        String customBalances = configOpt.map(SummaryConfig::getCustomBalances).orElse(null);
        String statusesJson = configOpt.map(SummaryConfig::getStatuses).orElse(null);
        String movementSectionJson = configOpt.map(SummaryConfig::getMovementSection).orElse(null);
        String submissionSource = configOpt.map(SummaryConfig::getSubmissionSource).orElse(null);
        String headerConfigJson = configOpt.map(SummaryConfig::getHeaderConfig).orElse(null);
        String headerOrientation = configOpt.map(SummaryConfig::getHeaderOrientation).orElse("HORIZONTAL");
        if (activeGls.isEmpty()) {
            throw new IllegalStateException("No active reconciliation GLs found for this module");
        }


        workbook = new SXSSFWorkbook(SUMMARY_STREAMING_ROW_WINDOW);
        workbook.setZip64Mode(Zip64Mode.AsNeeded);
        workbook.setForceFormulaRecalculation(true);
        SummaryExcelStyles styles = new SummaryExcelStyles(workbook);
        Map<String, Object> tree = computationTreeJson != null
                ? objectMapper.readValue(computationTreeJson, new TypeReference<LinkedHashMap<String, Object>>() {})
                : null;
        Sheet sheet = workbook.createSheet(resolvePrimaryWorksheetSheetName(tree, moduleName));
        List<ConfiguredStatusSection> configuredStatusSections = parseConfiguredStatusSections(statusesJson);
        List<StatusDisplayColumn> displayColumns = parseStatusDisplayColumns(tree != null ? tree.get("displayColumns") : null);
        List<StatusDisplayColumn> combinedDisplayColumns = prependGlColumns(displayColumns);
        Map<ChargeSummaryKey, Double> chargeTotalsByReconDate = new LinkedHashMap<>();
        long[] totalRenderedRecords = new long[]{0L};

        boolean useWorksheetOrdering = hasWorksheetLayout(tree);

        int rowIdx;
        if (useWorksheetOrdering) {
            rowIdx = renderWorksheetOrderedLayout(
                    workbook,
                    sheet,
                    activeGls,
                    reconDate,
                    styles,
                    tree,
                    headerConfigJson,
                    headerOrientation,
                    customBalances,
                    sessionId,
                    chargeTotalsByReconDate,
                    combinedDisplayColumns,
                    totalRenderedRecords,
                    configuredStatusSections,
                    branchNameHeaderLabel
            );
            if (chargeTotalsByReconDate.isEmpty() && !configuredStatusSections.isEmpty()) {
                backfillWorksheetChargeTotalsFromConfiguredStatuses(
                        configuredStatusSections,
                        activeGls,
                        reconDate,
                        sessionId,
                        chargeTotalsByReconDate
                );
            }
        } else {
            rowIdx = renderSummaryMatrix(
                    workbook,
                    sheet,
                    activeGls,
                    reconDate,
                    styles,
                    tree,
                    headerConfigJson,
                    headerOrientation,
                    customBalances,
                    sessionId,
                    configuredStatusSections,
                    branchNameHeaderLabel
            );

            if (tree != null) {
                rowIdx += 2;

                List<String> worksheetStatusKeys = extractWorksheetStatusKeys(tree);
                if (!worksheetStatusKeys.isEmpty()) {
                    for (String statusKey : worksheetStatusKeys) {
                        rowIdx = renderCombinedStatusSection(
                                sheet,
                                rowIdx,
                                statusKey,
                                activeGls,
                                reconDate,
                                styles,
                                chargeTotalsByReconDate,
                                combinedDisplayColumns,
                                sessionId,
                                totalRenderedRecords
                        );
                    }
                } else if (!configuredStatusSections.isEmpty()) {
                    for (ConfiguredStatusSection statusSection : configuredStatusSections) {
                        rowIdx = renderCombinedConfiguredStatusSection(
                                sheet,
                                rowIdx,
                                statusSection,
                                activeGls,
                                reconDate,
                                styles,
                                chargeTotalsByReconDate,
                                combinedDisplayColumns,
                                sessionId,
                                totalRenderedRecords
                        );
                    }
                } else {
                    List<String> statusKeys = extractStatusKeys(tree);
                    for (String statusKey : statusKeys) {
                        rowIdx = renderCombinedStatusSection(
                                sheet,
                                rowIdx,
                                statusKey,
                                activeGls,
                                reconDate,
                                styles,
                                chargeTotalsByReconDate,
                                combinedDisplayColumns,
                                sessionId,
                                totalRenderedRecords
                        );
                    }
                }
            }
        }

        if (!chargeTotalsByReconDate.isEmpty()) {
            rowIdx += 2;
            rowIdx = writeChargesSummarySection(sheet, rowIdx, chargeTotalsByReconDate, combinedDisplayColumns, styles, reconDate);
        }

        if (startDate != null) {
            MovementSectionConfig movementSectionConfig = parseMovementSectionConfig(movementSectionJson);
            renderMovementSheet(workbook, styles, activeGls, startDate, reconDate, sessionId, movementSectionConfig);
        }

        applySummaryReportBranding(workbook, sheet, styles, combinedDisplayColumns.size());

        log.info("Summary export sections rendered total records: {} (moduleId={}, reconDate={}, scope=GENERAL)",
                totalRenderedRecords[0], moduleId, reconDate);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();

        audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.SUCCESS,
                Map.of("moduleId", moduleId, "moduleName", moduleName, "reconDate", reconDate, "layout", "accumulated"),
                "Generated accumulated summary report for module: " + moduleName);
        return out.toByteArray();
        } catch (Exception e) {
            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.FAILED,
                    Map.of("moduleId", String.valueOf(moduleId), "moduleName", String.valueOf(moduleName), "reconDate", String.valueOf(reconDate), "layout", "accumulated", "reason", String.valueOf(e.getMessage())),
                    "Failed to generate accumulated summary report for module: " + moduleName);
            throw e;
        } finally {
            if (workbook != null) {
                workbook.dispose();
            }
            clearTemplateSourceCache();
            clearStatusTransactionsCache();
            clearRequestedBranchFilter();
        }
    }

    public byte[] generateSummaryExcelForGl(
            Date reconDate,
            Long moduleId,
            String moduleName,
            Long glMaintenanceId,
            Long sessionId,
            String branchCode
    ) throws Exception {
        SXSSFWorkbook workbook = null;
        try {
            setRequestedBranchFilter(moduleId, branchCode);
            List<GlMaintenance> activeGls = glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId)
                .stream()
                .filter(gl -> glMaintenanceId != null && glMaintenanceId.equals(gl.getId()))
                .toList();

            if (activeGls.isEmpty()) {
                throw new IllegalStateException("No active reconciliation GLs found for this module and GL");
            }

            workbook = new SXSSFWorkbook(SUMMARY_STREAMING_ROW_WINDOW);
            workbook.setZip64Mode(Zip64Mode.AsNeeded);
            workbook.setForceFormulaRecalculation(true);
            SummaryExcelStyles styles = new SummaryExcelStyles(workbook);

            renderGlSummarySheet(workbook, styles, activeGls.getFirst(), moduleId, moduleName, reconDate, sessionId, branchCode, null);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            workbook.close();

            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.SUCCESS,
                    Map.of("moduleId", moduleId, "moduleName", moduleName, "glMaintenanceId", glMaintenanceId, "reconDate", reconDate),
                    "Generated per-GL summary report for module: " + moduleName);
            return out.toByteArray();
        } catch (Exception e) {
            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.FAILED,
                    Map.of("moduleId", String.valueOf(moduleId), "moduleName", String.valueOf(moduleName), "glMaintenanceId", String.valueOf(glMaintenanceId), "reconDate", String.valueOf(reconDate), "reason", String.valueOf(e.getMessage())),
                    "Failed to generate per-GL summary report for module: " + moduleName);
            throw e;
        } finally {
            if (workbook != null) {
                workbook.dispose();
            }
            clearTemplateSourceCache();
            clearStatusTransactionsCache();
            clearRequestedBranchFilter();
        }
    }

    /** Module-level "per GL" summary: one workbook, one sheet per active GL).*/
    public byte[] generateSummaryExcelPerGlSheets(Date reconDate, Long moduleId, String moduleName, Long sessionId, String branchCode) throws Exception {
        SXSSFWorkbook workbook = null;
        try {
            setRequestedBranchFilter(moduleId, branchCode);
            List<GlMaintenance> activeGls = glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId);
            if (activeGls.isEmpty()) {
                throw new IllegalStateException("No active reconciliation GLs found for this module");
            }

            workbook = new SXSSFWorkbook(SUMMARY_STREAMING_ROW_WINDOW);
            workbook.setZip64Mode(Zip64Mode.AsNeeded);
            workbook.setForceFormulaRecalculation(true);
            SummaryExcelStyles styles = new SummaryExcelStyles(workbook);

            Set<String> usedSheetNames = new HashSet<>();
            long totalRenderedRecords = 0L;
            for (GlMaintenance gl : activeGls) {
                totalRenderedRecords += renderGlSummarySheet(workbook, styles, gl, moduleId, moduleName, reconDate, sessionId, branchCode, usedSheetNames);
            }

            log.info("Summary export (per-GL sheets) rendered total records: {} (moduleId={}, reconDate={}, gls={})",
                    totalRenderedRecords, moduleId, reconDate, activeGls.size());

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            workbook.close();

            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.SUCCESS,
                    Map.of("moduleId", moduleId, "moduleName", moduleName, "reconDate", reconDate, "layout", "per-gl-sheets", "glCount", activeGls.size()),
                    "Generated per-GL-sheets summary report for module: " + moduleName);
            return out.toByteArray();
        } catch (Exception e) {
            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.DOWNLOAD, AuditEventStatus.FAILED,
                    Map.of("moduleId", String.valueOf(moduleId), "moduleName", String.valueOf(moduleName), "reconDate", String.valueOf(reconDate), "layout", "per-gl-sheets", "reason", String.valueOf(e.getMessage())),
                    "Failed to generate per-GL-sheets summary report for module: " + moduleName);
            throw e;
        } finally {
            if (workbook != null) {
                workbook.dispose();
            }
            clearTemplateSourceCache();
            clearStatusTransactionsCache();
            clearRequestedBranchFilter();
        }
    }

    /**
     * Renders one GL's summary into a new sheet on the given shared workbook. Shared by generateSummaryExcelForGl and deduped since every GL's sheet lands in the same workbook). Returns records rendered.
     */
    private long renderGlSummarySheet(
            SXSSFWorkbook workbook,
            SummaryExcelStyles styles,
            GlMaintenance gl,
            Long moduleId,
            String moduleName,
            Date reconDate,
            Long sessionId,
            String branchCode,
            Set<String> usedSheetNames
    ) throws Exception {
        List<GlMaintenance> activeGls = List.of(gl);
        Long glMaintenanceId = gl.getId();

        String requestedBranchMode = resolveRequestedBranchMode(branchCode);
        Optional<SummaryConfig> configOpt = findPerGlSummaryConfig(moduleId, glMaintenanceId, requestedBranchMode)
                .or(() -> "PER_BRANCH".equals(requestedBranchMode)
                        ? findPerGlSummaryConfig(moduleId, glMaintenanceId, "ACCUMULATED")
                        : Optional.empty())
                .or(() -> findSummaryConfigByScope(moduleId, "GENERAL", requestedBranchMode))
                .or(() -> "PER_BRANCH".equals(requestedBranchMode)
                        ? findSummaryConfigByScope(moduleId, "GENERAL", "ACCUMULATED")
                        : Optional.empty())
                .or(() -> summaryConfigRepository.findByModuleTypeId(moduleId));
        String branchNameHeaderLabel = null;
        if (requestedBranchMode.equals("PER_BRANCH")) {
            ReconBranches reconBranch = reconBranchesRepository.findByBranchCode(branchCode)
                    .orElseThrow(() -> new RuntimeException("Branch not found for code: " + branchCode));

            branchNameHeaderLabel = reconBranch.getName();
        }


        log.info("GL Maintenance {}", glMaintenanceId);

        String computationTreeJson = configOpt.map(SummaryConfig::getSummaryComputationTree).orElse(null);
        String customBalances = configOpt.map(SummaryConfig::getCustomBalances).orElse(null);
        String statusesJson = configOpt.map(SummaryConfig::getStatuses).orElse(null);
        String submissionSource = configOpt.map(SummaryConfig::getSubmissionSource).orElse(null);
        String headerConfigJson = configOpt.map(SummaryConfig::getHeaderConfig).orElse(null);
        String headerOrientation = configOpt.map(SummaryConfig::getHeaderOrientation).orElse("HORIZONTAL");

        Map<String, Object> tree = computationTreeJson != null
                ? objectMapper.readValue(computationTreeJson, new TypeReference<LinkedHashMap<String, Object>>() {})
                : null;

        String sheetName = resolvePrimaryWorksheetSheetName(tree, moduleName);
        if (usedSheetNames != null) {
            String glLabel = gl.getGlNumber() != null && !gl.getGlNumber().isBlank() ? gl.getGlNumber() : String.valueOf(gl.getId());
            String qualified = sanitizeWorksheetName(sheetName + "_" + glLabel);
            sheetName = buildUniqueSheetName(qualified != null && !qualified.isBlank() ? qualified : sanitizeWorksheetName("GL_" + gl.getId()), usedSheetNames);
            usedSheetNames.add(sheetName);
        }
        Sheet sheet = workbook.createSheet(sheetName);
        List<ConfiguredStatusSection> configuredStatusSections = parseConfiguredStatusSections(statusesJson);
        List<StatusDisplayColumn> displayColumns = parseStatusDisplayColumns(tree != null ? tree.get("displayColumns") : null);
        List<StatusDisplayColumn> combinedDisplayColumns = prependGlColumns(displayColumns);
        Map<ChargeSummaryKey, Double> chargeTotalsByReconDate = new LinkedHashMap<>();
        long[] totalRenderedRecords = new long[]{0L};

        boolean useWorksheetOrdering = hasWorksheetLayout(tree);

        int rowIdx;
        if (useWorksheetOrdering) {
            rowIdx = renderWorksheetOrderedLayout(
                    workbook,
                    sheet,
                    activeGls,
                    reconDate,
                    styles,
                    tree,
                    headerConfigJson,
                    headerOrientation,
                    customBalances,
                    sessionId,
                    chargeTotalsByReconDate,
                    combinedDisplayColumns,
                    totalRenderedRecords,
                    configuredStatusSections,
                    branchNameHeaderLabel
            );
            if (chargeTotalsByReconDate.isEmpty() && !configuredStatusSections.isEmpty()) {
                backfillWorksheetChargeTotalsFromConfiguredStatuses(
                        configuredStatusSections,
                        activeGls,
                        reconDate,
                        sessionId,
                        chargeTotalsByReconDate
                );
            }
        } else {
            rowIdx = renderSummaryMatrix(
                    workbook,
                    sheet,
                    activeGls,
                    reconDate,
                    styles,
                    tree,
                    headerConfigJson,
                    headerOrientation,
                    customBalances,
                    sessionId,
                    configuredStatusSections,
                    branchNameHeaderLabel
            );

            if (tree != null) {
                rowIdx += 2;

                List<String> worksheetStatusKeys = extractWorksheetStatusKeys(tree);
                if (!worksheetStatusKeys.isEmpty()) {
                    for (String statusKey : worksheetStatusKeys) {
                        rowIdx = renderCombinedStatusSection(
                                sheet,
                                rowIdx,
                                statusKey,
                                activeGls,
                                reconDate,
                                styles,
                                chargeTotalsByReconDate,
                                combinedDisplayColumns,
                                sessionId,
                                totalRenderedRecords
                        );
                    }
                } else if (!configuredStatusSections.isEmpty()) {
                    for (ConfiguredStatusSection statusSection : configuredStatusSections) {
                        rowIdx = renderCombinedConfiguredStatusSection(
                                sheet,
                                rowIdx,
                                statusSection,
                                activeGls,
                                reconDate,
                                styles,
                                chargeTotalsByReconDate,
                                combinedDisplayColumns,
                                sessionId,
                                totalRenderedRecords
                        );
                    }
                } else {
                    List<String> statusKeys = extractStatusKeys(tree);
                    for (String statusKey : statusKeys) {
                        rowIdx = renderCombinedStatusSection(
                                sheet,
                                rowIdx,
                                statusKey,
                                activeGls,
                                reconDate,
                                styles,
                                chargeTotalsByReconDate,
                                combinedDisplayColumns,
                                sessionId,
                                totalRenderedRecords
                        );
                    }
                }
            }
        }

        if (!chargeTotalsByReconDate.isEmpty()) {
            rowIdx += 2;
            rowIdx = writeChargesSummarySection(sheet, rowIdx, chargeTotalsByReconDate, combinedDisplayColumns, styles, reconDate);
        }

        applySummaryReportBranding(workbook, sheet, styles, combinedDisplayColumns.size());

        log.info("Summary export sections rendered total records: {} (moduleId={}, glMaintenanceId={}, reconDate={}, scope=PER_GL)",
                totalRenderedRecords[0], moduleId, glMaintenanceId, reconDate);

        return totalRenderedRecords[0];
    }

    /**
     * Lightweight preview of just the configured calculation rows
     */
    public List<SummaryPreviewRow> getSummaryPreviewValues(Date reconDate, Long moduleId, Long glMaintenanceId, Long sessionId, String branchCode) throws Exception {
        try {
            setRequestedBranchFilter(moduleId, branchCode);
            String requestedBranchMode = resolveRequestedBranchMode(branchCode);

            List<GlMaintenance> activeGls = glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId);
            if (glMaintenanceId != null) {
                activeGls = activeGls.stream().filter(gl -> glMaintenanceId.equals(gl.getId())).toList();
            }
            if (activeGls.isEmpty()) {
                throw new IllegalStateException("No active reconciliation GLs found for this module" + (glMaintenanceId != null ? " and GL" : ""));
            }

            Optional<SummaryConfig> configOpt = glMaintenanceId != null
                    ? findPerGlSummaryConfig(moduleId, glMaintenanceId, requestedBranchMode)
                        .or(() -> "PER_BRANCH".equals(requestedBranchMode) ? findPerGlSummaryConfig(moduleId, glMaintenanceId, "ACCUMULATED") : Optional.empty())
                        .or(() -> findSummaryConfigByScope(moduleId, "GENERAL", requestedBranchMode))
                        .or(() -> "PER_BRANCH".equals(requestedBranchMode) ? findSummaryConfigByScope(moduleId, "GENERAL", "ACCUMULATED") : Optional.empty())
                        .or(() -> summaryConfigRepository.findByModuleTypeId(moduleId))
                    : findSummaryConfigByScope(moduleId, "GENERAL", requestedBranchMode)
                        .or(() -> "PER_BRANCH".equals(requestedBranchMode) ? findSummaryConfigByScope(moduleId, "GENERAL", "ACCUMULATED") : Optional.empty())
                        .or(() -> summaryConfigRepository.findByModuleTypeId(moduleId));

            String computationTreeJson = configOpt.map(SummaryConfig::getSummaryComputationTree).orElse(null);
            String customBalances = configOpt.map(SummaryConfig::getCustomBalances).orElse(null);
            String statusesJson = configOpt.map(SummaryConfig::getStatuses).orElse(null);

            Map<String, Object> tree = computationTreeJson != null
                    ? objectMapper.readValue(computationTreeJson, new TypeReference<LinkedHashMap<String, Object>>() {})
                    : null;

            if (!hasWorksheetLayout(tree)) {
                throw new IllegalStateException(
                        "Preview isn't available for this module's summary config (legacy matrix layout) — download the report instead.");
            }

            List<ConfiguredStatusSection> configuredStatusSections = parseConfiguredStatusSections(statusesJson);
            List<WorksheetOrderedItem> orderedItems = extractWorksheetOrderedItems(tree).stream()
                    .filter(item -> !"section".equalsIgnoreCase(item.kind))
                    .filter(item -> item.sheetName == null || item.sheetName.isBlank())
                    .toList();
            Map<String, Map<String, Object>> calculationMap = extractCalculationMap(tree);
            Map<Long, Map<String, Double>> computedValuesByGl = new HashMap<>();

            List<SummaryPreviewRow> rows = new ArrayList<>();
            for (WorksheetOrderedItem item : orderedItems) {
                String label = resolveWorksheetLabel(item, activeGls, reconDate, sessionId);
                if (label == null || label.isBlank()) {
                    continue;
                }
                Map<String, Double> valuesByGl = new LinkedHashMap<>();
                for (GlMaintenance gl : activeGls) {
                    Map<String, Double> computedValues = computedValuesByGl.computeIfAbsent(gl.getId(), k -> new HashMap<>());
                    double value = isCalculatedWorksheetKind(item.kind)
                            ? evaluateWorksheetCalculationValue(item, calculationMap, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections)
                            : resolveValue(item.source, gl, reconDate, customBalances, sessionId, configuredStatusSections);
                    if (item.outputName != null && !item.outputName.isBlank()) {
                        registerOutputValue(computedValues, item.outputName, value);
                    }
                    valuesByGl.put(String.valueOf(gl.getId()), value);
                }
                rows.add(new SummaryPreviewRow(label, valuesByGl));
            }
            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.PREVIEW, AuditEventStatus.SUCCESS,
                    Map.of("moduleId", moduleId, "glMaintenanceId", String.valueOf(glMaintenanceId), "reconDate", reconDate),
                    "Previewed summary values for module id: " + moduleId);
            return rows;
        } catch (Exception e) {
            audit.log(SYSTEM_MODULES.SUMMARY, AuditEventType.PREVIEW, AuditEventStatus.FAILED,
                    Map.of("moduleId", String.valueOf(moduleId), "glMaintenanceId", String.valueOf(glMaintenanceId), "reconDate", String.valueOf(reconDate), "reason", String.valueOf(e.getMessage())),
                    "Failed to preview summary values for module id: " + moduleId);
            throw e;
        } finally {
            clearTemplateSourceCache();
            clearStatusTransactionsCache();
            clearRequestedBranchFilter();
        }
    }

    private static final int SUMMARY_DATA_START_COLUMN = 4;
    private static final int SUMMARY_HEADER_LABEL_START_COLUMN = 2;

    private String resolvePrimaryWorksheetSheetName(Map<String, Object> tree, String moduleName) {
        String fallback = resolveCombinedSheetName(moduleName);
        if (!hasWorksheetLayout(tree)) {
            return fallback;
        }

        Object sheetObj = tree.get("sheet");
        if (!(sheetObj instanceof Map<?, ?> sheet)) {
            return fallback;
        }

        Object sheetsObj = sheet.get("sheets");
        if (!(sheetsObj instanceof List<?> rawSheets) || rawSheets.isEmpty()) {
            return fallback;
        }

        Object firstSheetObj = rawSheets.get(0);
        if (!(firstSheetObj instanceof Map<?, ?> firstSheet)) {
            return fallback;
        }

        String configuredName = sanitizeWorksheetName(Objects.toString(firstSheet.get("name"), "").trim());
        return configuredName == null || configuredName.isBlank() ? fallback : configuredName;
    }

    private String resolveCombinedSheetName(String moduleName) {
        String fallback = "Summary";
        String candidate = moduleName == null ? fallback : moduleName.trim();
        if (candidate.isBlank()) {
            candidate = fallback;
        }

        candidate = candidate
                .replace("\\", "-")
                .replace("/", "-")
                .replace("*", "-")
                .replace("?", "")
                .replace(":", "-")
                .replace("[", "(")
                .replace("]", ")");

        return candidate.length() > 31 ? candidate.substring(0, 31) : candidate;
    }

    private int renderSummaryMatrix(
            Workbook workbook,
            Sheet sheet,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<String, Object> tree,
            String headerConfigJson,
            String headerOrientation,
            String customBalances,
            Long sessionId,
            List<ConfiguredStatusSection> configuredStatusSections,
            String branchNameHeaderLabel
    ) {
        List<SummaryColumnData> summaryColumns = new ArrayList<>();

        for (GlMaintenance gl : activeGls) {
            String tempSheetName = "__tmp_summary_" + gl.getId() + "_" + System.nanoTime();
            Sheet tempSheet = workbook.createSheet(tempSheetName);
            if (tempSheet instanceof SXSSFSheet streamingSheet) {
                streamingSheet.setRandomAccessWindowSize(-1);
            }
            int tempRowIdx = 4;

            if (tree != null) {
                if (isNestedCalculationTree(tree)) {
                    tempRowIdx = renderCalculationSteps(tempSheet, tempRowIdx, tree, gl, reconDate, styles, customBalances, sessionId, configuredStatusSections);
                } else {
                    tempRowIdx = renderComputationTree(tempSheet, tempRowIdx, tree, gl, reconDate, styles, customBalances, sessionId, configuredStatusSections);
                }
            }

            List<SummaryMetricCell> metrics = extractSummaryMetricCells(tempSheet, 4, tempRowIdx);
            summaryColumns.add(new SummaryColumnData(gl.getGlNumber(), gl.getGlName(), metrics));
            workbook.removeSheetAt(workbook.getSheetIndex(tempSheet));
        }

        Row dateRow = sheet.createRow(1);
        dateRow.setHeightInPoints(26);
        createCell(dateRow, SUMMARY_HEADER_LABEL_START_COLUMN, "STATEMENT DATE", styles.headerLabel);
        createCell(dateRow, SUMMARY_DATA_START_COLUMN, new SimpleDateFormat("dd/MM/yyyy").format(reconDate), styles.headerValue);

        Row glNoLabelRow = sheet.createRow(2);
        glNoLabelRow.setHeightInPoints(26);
        createCell(glNoLabelRow, SUMMARY_HEADER_LABEL_START_COLUMN, "GL NO", styles.headerLabel);

        Row glNameLabelRow = sheet.createRow(3);
        glNameLabelRow.setHeightInPoints(26);
        createCell(glNameLabelRow, SUMMARY_HEADER_LABEL_START_COLUMN, "GL NAME", styles.headerLabel);

        for (int index = 0; index < summaryColumns.size(); index++) {
            int columnIndex = SUMMARY_DATA_START_COLUMN + index;
            SummaryColumnData columnData = summaryColumns.get(index);
            createCell(glNoLabelRow, columnIndex, columnData.glNumber(), styles.headerValue);
            createCell(glNameLabelRow, columnIndex, columnData.glName(), styles.headerValue);
        }

        int metricStartRow = renderHeaderSection(sheet, activeGls, reconDate, styles, headerConfigJson, headerOrientation, branchNameHeaderLabel);
        int metricCount = summaryColumns.stream()
                .map(SummaryColumnData::metrics)
                .mapToInt(List::size)
                .max()
                .orElse(0);

        for (int metricIndex = 0; metricIndex < metricCount; metricIndex++) {
            Row row = sheet.createRow(metricStartRow + metricIndex);
            row.setHeightInPoints(24);

            String label = "";
            for (SummaryColumnData columnData : summaryColumns) {
                if (columnData.metrics().size() > metricIndex) {
                    label = columnData.metrics().get(metricIndex).label();
                    break;
                }
            }
            createCell(row, SUMMARY_HEADER_LABEL_START_COLUMN, label, styles.headerLabel);
            mergeSummaryLabelColumns(sheet, row);

            for (int glIndex = 0; glIndex < summaryColumns.size(); glIndex++) {
                List<SummaryMetricCell> metrics = summaryColumns.get(glIndex).metrics();
                if (metrics.size() <= metricIndex) {
                    continue;
                }

                SummaryMetricCell metric = metrics.get(metricIndex);
                Cell cell = row.createCell(SUMMARY_DATA_START_COLUMN + glIndex);
                cell.setCellValue(metric.value());
                if (metric.style() != null) {
                    cell.setCellStyle(metric.style());
                }
            }
        }

        return metricStartRow + metricCount;
    }

    private boolean hasWorksheetLayout(Map<String, Object> tree) {
        if (tree == null) {
            return false;
        }
        Object sheet = tree.get("sheet");
        if (!(sheet instanceof Map<?, ?> sheetMap)) {
            return false;
        }
        Object cells = sheetMap.get("cells");
        return cells instanceof Map<?, ?> cellMap && !cellMap.isEmpty();
    }

    protected Optional<SummaryConfig> findSummaryConfigByScope(Long moduleId, String scope, String branchMode) {
        if (moduleId == null || scope == null || scope.isBlank()) {
            return Optional.empty();
        }
        List<SummaryConfig> configs = summaryConfigRepository.findAllByModuleTypeIdAndSummaryScope(moduleId, scope);
        if (configs == null || configs.isEmpty()) {
            return Optional.empty();
        }

        String normalizedBranchMode = normalizeBranchMode(branchMode);
        return configs.stream()
                .filter(config -> Objects.equals(resolveStoredBranchMode(config), normalizedBranchMode))
                .findFirst();
    }

    public Optional<SummaryConfig> findPerGlSummaryConfig(Long moduleId, Long glMaintenanceId, String branchMode) {
        if (moduleId == null || glMaintenanceId == null) {
            return Optional.empty();
        }
        List<SummaryConfig> configs = summaryConfigRepository.findAllByModuleTypeIdAndSummaryScope(moduleId, "PER_GL");
        if (configs == null || configs.isEmpty()) {
            return Optional.empty();
        }

        String normalizedBranchMode = normalizeBranchMode(branchMode);

        for (SummaryConfig config : configs) {
            if (!Objects.equals(resolveStoredBranchMode(config), normalizedBranchMode)) {
                continue;
            }
            if (config.getGlMaintenanceId() != null && glMaintenanceId.equals(config.getGlMaintenanceId())) {
                return Optional.of(config);
            }

            List<Long> glIds = parseGlMaintenanceIds(config.getGlMaintenanceIds());
            if (glIds.contains(glMaintenanceId)) {
                return Optional.of(config);
            }
        }

        return Optional.empty();
    }

    protected String resolveRequestedBranchMode(String branchCode) {
        return normalizeBranchMode(branchCode == null || branchCode.isBlank() ? "ACCUMULATED" : "PER_BRANCH");
    }

    private String resolveStoredBranchMode(SummaryConfig config) {
        return normalizeBranchMode(config == null ? null : config.getBranchMode());
    }

    private String normalizeBranchMode(String branchMode) {
        if (branchMode == null || branchMode.isBlank()) {
            return "ACCUMULATED";
        }
        String normalized = branchMode.trim().toUpperCase(Locale.ROOT);
        return "PER_BRANCH".equals(normalized) ? "PER_BRANCH" : "ACCUMULATED";
    }

    @SuppressWarnings("unchecked")
    private List<Long> parseGlMaintenanceIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            List<?> parsed = objectMapper.readValue(raw, List.class);
            return parsed.stream()
                    .map(value -> {
                        if (value instanceof Number number) {
                            return number.longValue();
                        }
                        try {
                            return Long.parseLong(Objects.toString(value, "0"));
                        } catch (Exception e) {
                            return null;
                        }
                    })
                    .filter(Objects::nonNull)
                    .toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private int renderWorksheetOrderedLayout(
            Workbook workbook,
            Sheet sheet,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<String, Object> tree,
            String headerConfigJson,
            String headerOrientation,
            String customBalances,
            Long sessionId,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> combinedDisplayColumns,
            long[] totalRenderedRecords,
            List<ConfiguredStatusSection> configuredStatusSections,
            String branchNameHeaderLabel
    ) {
        List<WorksheetOrderedItem> orderedItems = extractWorksheetOrderedItems(tree);
        Map<String, List<WorksheetOrderedItem>> externalSheetItems = extractExternalSheetItems(orderedItems);
        orderedItems = orderedItems.stream()
                .filter(item -> item.sheetName == null || item.sheetName.isBlank())
                .toList();
        Map<String, Map<String, Object>> calculationMap = extractCalculationMap(tree);
        Map<Long, Map<String, Double>> computedValuesByGl = new HashMap<>();
        Map<Long, Map<String, OutputCellRef>> outputCellsByGl = new HashMap<>();
        int[] worksheetValueStartColumn = new int[]{SUMMARY_DATA_START_COLUMN};

        renderExternalWorksheetSheets(
                workbook,
                externalSheetItems,
                activeGls,
                reconDate,
                styles,
                customBalances,
                sessionId,
                chargeTotalsByReconDate,
                combinedDisplayColumns,
                totalRenderedRecords,
                calculationMap,
                configuredStatusSections
        );

        int rowIdx;
        if (isVerticalHeader(headerOrientation)) {
            List<WorksheetOrderedItem> prefaceItems = extractWorksheetPrefaceItems(orderedItems);
            rowIdx = renderVerticalWorksheetHeaderWithPreface(
                sheet,
                activeGls,
                reconDate,
                styles,
                headerConfigJson,
                prefaceItems,
                calculationMap,
                customBalances,
                sessionId,
                computedValuesByGl,
                outputCellsByGl,
                configuredStatusSections
            );
            orderedItems = orderedItems.subList(prefaceItems.size(), orderedItems.size());
        } else {
            rowIdx = renderHeaderSection(sheet, activeGls, reconDate, styles, headerConfigJson, headerOrientation, branchNameHeaderLabel);
        }

        Set<String> renderedBranchGroups = new HashSet<>();
        for (WorksheetOrderedItem item : orderedItems) {
            if (item.branchSplitGroupId != null && !item.branchSplitGroupId.isBlank()) {
                if (!renderedBranchGroups.add(item.branchSplitGroupId)) {
                    continue;
                }
                List<WorksheetOrderedItem> groupedItems = orderedItems.stream()
                        .filter(candidate -> Objects.equals(candidate.branchSplitGroupId, item.branchSplitGroupId))
                        .sorted(Comparator.comparingInt((WorksheetOrderedItem candidate) -> candidate.row).thenComparingInt(candidate -> candidate.col))
                        .toList();
                rowIdx = renderWorksheetBranchSplitGroup(
                        sheet,
                        rowIdx,
                        groupedItems,
                        activeGls,
                        reconDate,
                        styles,
                        customBalances,
                        sessionId,
                        chargeTotalsByReconDate,
                        combinedDisplayColumns,
                        totalRenderedRecords,
                        calculationMap,
                        configuredStatusSections,
                        computedValuesByGl,
                        outputCellsByGl,
                        worksheetValueStartColumn
                );
                continue;
            }

            rowIdx = renderWorksheetOrderedItem(
                    sheet,
                    rowIdx,
                    item,
                    activeGls,
                    reconDate,
                    styles,
                    customBalances,
                    sessionId,
                    chargeTotalsByReconDate,
                    combinedDisplayColumns,
                    totalRenderedRecords,
                    calculationMap,
                    configuredStatusSections,
                    computedValuesByGl,
                    outputCellsByGl,
                    null,
                    worksheetValueStartColumn
            );
        }

        return rowIdx;
    }

    private int renderWorksheetBranchSplitGroup(
            Sheet sheet,
            int rowIdx,
            List<WorksheetOrderedItem> groupedItems,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            String customBalances,
            Long sessionId,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> combinedDisplayColumns,
            long[] totalRenderedRecords,
            Map<String, Map<String, Object>> calculationMap,
            List<ConfiguredStatusSection> configuredStatusSections,
            Map<Long, Map<String, Double>> computedValuesByGl,
            Map<Long, Map<String, OutputCellRef>> outputCellsByGl,
            int[] worksheetValueStartColumn
    ) {
        List<BranchRenderContext> branches = sortBranchRenderContexts(resolveBranchRenderContexts(activeGls));
        if (branches.isEmpty()) {
            for (WorksheetOrderedItem item : groupedItems) {
                rowIdx = renderWorksheetOrderedItem(
                        sheet,
                        rowIdx,
                        item,
                        activeGls,
                        reconDate,
                        styles,
                        customBalances,
                        sessionId,
                        chargeTotalsByReconDate,
                        combinedDisplayColumns,
                        totalRenderedRecords,
                        calculationMap,
                        configuredStatusSections,
                        cloneComputedValuesByGl(computedValuesByGl),
                        cloneOutputCellsByGl(outputCellsByGl),
                        null,
                        worksheetValueStartColumn
                );
            }
            return rowIdx;
        }

        boolean firstBranch = true;
        for (BranchRenderContext branchContext : branches) {
            if (!firstBranch) {
                rowIdx = renderBranchSeparatorRow(sheet, rowIdx, activeGls.size(), styles);
            }
            firstBranch = false;

            Map<Long, Map<String, Double>> localComputedValues = cloneComputedValuesByGl(computedValuesByGl);
            Map<Long, Map<String, OutputCellRef>> localOutputCells = cloneOutputCellsByGl(outputCellsByGl);
            for (WorksheetOrderedItem item : groupedItems) {
                rowIdx = renderWorksheetOrderedItem(
                        sheet,
                        rowIdx,
                        item,
                        activeGls,
                        reconDate,
                        styles,
                        customBalances,
                        sessionId,
                        chargeTotalsByReconDate,
                        combinedDisplayColumns,
                        totalRenderedRecords,
                        calculationMap,
                        configuredStatusSections,
                        localComputedValues,
                        localOutputCells,
                        branchContext,
                        worksheetValueStartColumn
                );
            }
        }

        return rowIdx;
    }

    private int renderWorksheetOrderedItem(
            Sheet sheet,
            int rowIdx,
            WorksheetOrderedItem item,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            String customBalances,
            Long sessionId,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> combinedDisplayColumns,
            long[] totalRenderedRecords,
            Map<String, Map<String, Object>> calculationMap,
            List<ConfiguredStatusSection> configuredStatusSections,
            Map<Long, Map<String, Double>> computedValuesByGl,
            Map<Long, Map<String, OutputCellRef>> outputCellsByGl,
            BranchRenderContext branchContext,
            int[] worksheetValueStartColumn
    ) {
        if ("section".equalsIgnoreCase(item.kind)) {
            cacheWorksheetSectionOutputValues(
                    item,
                    activeGls,
                    reconDate,
                    customBalances,
                    sessionId,
                    computedValuesByGl,
                    configuredStatusSections,
                    branchContext
            );
            int nextRowIdx = renderWorksheetSectionItem(
                    sheet,
                    rowIdx,
                    item,
                    activeGls,
                    reconDate,
                    styles,
                    chargeTotalsByReconDate,
                    combinedDisplayColumns,
                    sessionId,
                    totalRenderedRecords,
                    configuredStatusSections,
                    branchContext
            );
            worksheetValueStartColumn[0] = resolveWorksheetSectionAmountColumn(
                    item,
                    configuredStatusSections,
                    combinedDisplayColumns
            );
            return nextRowIdx;
        }

        boolean calculated = isCalculatedWorksheetKind(item.kind);
        double[] values = new double[activeGls.size()];

        for (int glIndex = 0; glIndex < activeGls.size(); glIndex++) {
            GlMaintenance gl = activeGls.get(glIndex);
            Map<String, Double> computedValues = computedValuesByGl.computeIfAbsent(gl.getId(), key -> new HashMap<>());
            double value;

            if (calculated) {
                value = evaluateWorksheetCalculationValue(item, calculationMap, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, branchContext);
            } else {
                Double cachedValue = findOutputValue(computedValues, item.source);
                if (cachedValue != null) {
                    value = cachedValue;
                } else {
                    value = resolveValue(item.source, gl, reconDate, customBalances, sessionId, configuredStatusSections, branchContext);
                }
                computedValues.put(item.source, value);
            }

            if (item.outputName != null && !item.outputName.isBlank()) {
                registerOutputValue(computedValues, item.outputName, value);
            }

            values[glIndex] = value;
        }

        // Direct (non-calculated) values that are zero for every GL are omitted entirely — label included — per reporting requirement.
        if (!calculated && isZeroAcrossAllGls(values)) {
            return rowIdx;
        }

        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(24);
        int currentExcelRow = row.getRowNum() + 1;

        createCell(row, SUMMARY_HEADER_LABEL_START_COLUMN, resolveWorksheetLabel(item, activeGls, reconDate, sessionId, branchContext), styles.headerLabel);
        mergeSummaryLabelColumns(sheet, row, worksheetValueStartColumn[0] - 1);

        for (int glIndex = 0; glIndex < activeGls.size(); glIndex++) {
            GlMaintenance gl = activeGls.get(glIndex);
            Map<String, OutputCellRef> outputCells = outputCellsByGl.computeIfAbsent(gl.getId(), key -> new HashMap<>());
            double value = values[glIndex];

            int valueColumnIndex = worksheetValueStartColumn[0] + glIndex;
            Cell cell = row.createCell(valueColumnIndex);
            if (calculated) {
                String excelFormula = buildWorksheetExcelFormula(item, calculationMap, outputCells);
                if (excelFormula != null && !excelFormula.isBlank()) {
                    cell.setCellFormula(excelFormula);
                }
                cell.setCellValue(normalizeSummaryValue(value));
                cell.setCellStyle(resolveCalculationCellStyle(item.kind, value, branchContext, styles));
            } else {
                cell.setCellValue(normalizeSummaryValue(value));
                cell.setCellStyle(styles.summaryAmount);
            }

            if (item.outputName != null && !item.outputName.isBlank()) {
                registerOutputCell(outputCells, item.outputName, currentExcelRow, valueColumnIndex);
            }
        }

        return rowIdx + 1;
    }

    private boolean isZeroAcrossAllGls(double[] values) {
        for (double value : values) {
            if (Math.abs(value) > 0.0001) {
                return false;
            }
        }
        return true;
    }

    private int renderBranchSeparatorRow(Sheet sheet, int rowIdx, int glCount, SummaryExcelStyles styles) {
        Row row = sheet.createRow(rowIdx);
        row.setHeightInPoints(4);
        int lastColumn = Math.max(0, SUMMARY_DATA_START_COLUMN + Math.max(0, glCount - 1));
        for (int col = 0; col <= lastColumn; col++) {
            Cell cell = row.createCell(col);
            cell.setCellStyle(styles.branchSeparator);
        }
        return rowIdx + 1;
    }

    private Map<Long, Map<String, Double>> cloneComputedValuesByGl(Map<Long, Map<String, Double>> source) {
        Map<Long, Map<String, Double>> clone = new HashMap<>();
        for (Map.Entry<Long, Map<String, Double>> entry : source.entrySet()) {
            clone.put(entry.getKey(), new HashMap<>(entry.getValue()));
        }
        return clone;
    }

    private Map<Long, Map<String, OutputCellRef>> cloneOutputCellsByGl(Map<Long, Map<String, OutputCellRef>> source) {
        Map<Long, Map<String, OutputCellRef>> clone = new HashMap<>();
        for (Map.Entry<Long, Map<String, OutputCellRef>> entry : source.entrySet()) {
            clone.put(entry.getKey(), new HashMap<>(entry.getValue()));
        }
        return clone;
    }

    private void setRequestedBranchFilter(Long moduleId, String branchCode) {
        String normalizedBranchCode = normalizeSelectorToken(branchCode);
        if (normalizedBranchCode.isBlank()) {
            requestedBranchFilter.remove();
            return;
        }

        String resolvedCode = branchCode == null ? null : branchCode.trim();
        Long reconBranchId = null;
        String branchName = null;
        if (moduleId != null) {
            ReconBranches reconBranch = findReconBranchByCode(moduleId, resolvedCode).orElse(null);
            if (reconBranch != null) {
                reconBranchId = reconBranch.getId();
                branchName = reconBranch.getName();
            }
        }
        requestedBranchFilter.set(new BranchRenderContext(resolvedCode, branchName, reconBranchId));
    }

    private void clearRequestedBranchFilter() {
        requestedBranchFilter.remove();
    }

    private BranchRenderContext resolveEffectiveBranchContext(BranchRenderContext branchContext) {
        return branchContext != null ? branchContext : requestedBranchFilter.get();
    }

    private List<BranchRenderContext> resolveBranchRenderContexts(List<GlMaintenance> activeGls) {
        BranchRenderContext requestedBranch = requestedBranchFilter.get();
        if (requestedBranch != null) {
            return List.of(requestedBranch);
        }
        if (!isBranchModule(activeGls) || activeGls == null || activeGls.isEmpty()) {
            return Collections.emptyList();
        }

        Long moduleTypeId = activeGls.stream()
                .map(GlMaintenance::getModuleType)
                .filter(Objects::nonNull)
                .map(ModuleType::getId)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);

        if (moduleTypeId == null) {
            return Collections.emptyList();
        }

        return reconBranchesRepository.findByModuleTypeIdWithGls(moduleTypeId).stream()
                .map(branch -> new BranchRenderContext(branch.getBranchCode(), branch.getName(), branch.getId()))
                .toList();
    }

    private List<BranchRenderContext> sortBranchRenderContexts(List<BranchRenderContext> branchContexts) {
        if (branchContexts == null || branchContexts.isEmpty()) {
            return Collections.emptyList();
        }

        return branchContexts.stream()
                .sorted(Comparator.comparing(
                        BranchRenderContext::branchCode,
                        Comparator.nullsLast(new BranchCodeComparator())
                ).thenComparing(
                        BranchRenderContext::branchName,
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)
                ))
                .toList();
    }

    private Map<String, List<WorksheetOrderedItem>> extractExternalSheetItems(List<WorksheetOrderedItem> orderedItems) {
        Map<String, List<WorksheetOrderedItem>> grouped = new LinkedHashMap<>();
        for (WorksheetOrderedItem item : orderedItems) {
            String sheetName = sanitizeWorksheetName(item.sheetName);
            if (sheetName == null || sheetName.isBlank()) {
                continue;
            }
            grouped.computeIfAbsent(sheetName, key -> new ArrayList<>()).add(item);
        }
        return grouped;
    }

    private void renderExternalWorksheetSheets(
            Workbook workbook,
            Map<String, List<WorksheetOrderedItem>> groupedItems,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            String customBalances,
            Long sessionId,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> combinedDisplayColumns,
            long[] totalRenderedRecords,
            Map<String, Map<String, Object>> calculationMap,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        if (groupedItems == null || groupedItems.isEmpty()) {
            return;
        }

        Set<String> usedNames = new HashSet<>();
        for (int index = 0; index < workbook.getNumberOfSheets(); index++) {
            usedNames.add(workbook.getSheetName(index));
        }

        List<StatusDisplayColumn> externalSheetColumns = stripDefaultHeaderColumns(combinedDisplayColumns);

        for (Map.Entry<String, List<WorksheetOrderedItem>> entry : groupedItems.entrySet()) {
            String baseName = sanitizeWorksheetName(entry.getKey());
            if (baseName == null || baseName.isBlank()) {
                continue;
            }
            String sheetName = buildUniqueSheetName(baseName, usedNames);
            usedNames.add(sheetName);
            Sheet targetSheet = workbook.createSheet(sheetName);
            int rowIdx = 0;
            Map<Long, Map<String, Double>> sheetComputedValuesByGl = new HashMap<>();
            Map<Long, Map<String, OutputCellRef>> sheetOutputCellsByGl = new HashMap<>();
            int[] worksheetValueStartColumn = new int[]{SUMMARY_DATA_START_COLUMN};
            Set<String> renderedBranchGroups = new HashSet<>();
            List<WorksheetOrderedItem> items = entry.getValue().stream()
                    .sorted(Comparator.comparingInt((WorksheetOrderedItem item) -> item.row).thenComparingInt(item -> item.col))
                    .toList();

            for (WorksheetOrderedItem item : items) {
                if (item.branchSplitGroupId != null && !item.branchSplitGroupId.isBlank()) {
                    if (!renderedBranchGroups.add(item.branchSplitGroupId)) {
                        continue;
                    }
                    List<WorksheetOrderedItem> groupedBranchItems = items.stream()
                            .filter(candidate -> Objects.equals(candidate.branchSplitGroupId, item.branchSplitGroupId))
                            .sorted(Comparator.comparingInt((WorksheetOrderedItem candidate) -> candidate.row).thenComparingInt(candidate -> candidate.col))
                            .toList();
                    rowIdx = renderWorksheetBranchSplitGroup(
                            targetSheet,
                            rowIdx,
                            groupedBranchItems,
                            activeGls,
                            reconDate,
                            styles,
                            customBalances,
                            sessionId,
                            chargeTotalsByReconDate,
                            externalSheetColumns,
                            totalRenderedRecords,
                            calculationMap,
                            configuredStatusSections,
                            sheetComputedValuesByGl,
                            sheetOutputCellsByGl,
                            worksheetValueStartColumn
                    );
                    continue;
                }

                rowIdx = renderWorksheetOrderedItem(
                        targetSheet,
                        rowIdx,
                        item,
                        activeGls,
                        reconDate,
                        styles,
                        customBalances,
                        sessionId,
                        chargeTotalsByReconDate,
                        externalSheetColumns,
                        totalRenderedRecords,
                        calculationMap,
                        configuredStatusSections,
                        sheetComputedValuesByGl,
                        sheetOutputCellsByGl,
                        null,
                        worksheetValueStartColumn
                );
            }
            // External worksheet grids have no header writer to size them: labels sit in
            // column 0 and one value column per GL follows at the data start offset.
            ensureColumnWidth(targetSheet, 0, SUMMARY_LABEL_COLUMN_WIDTH);
            for (int glIndex = 0; glIndex < activeGls.size(); glIndex++) {
                ensureColumnWidth(targetSheet, SUMMARY_DATA_START_COLUMN + glIndex, SUMMARY_AMOUNT_COLUMN_WIDTH);
            }
        }
    }

    private void cacheWorksheetSectionOutputValues(
            WorksheetOrderedItem item,
            List<GlMaintenance> activeGls,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<Long, Map<String, Double>> computedValuesByGl,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        cacheWorksheetSectionOutputValues(item, activeGls, reconDate, customBalances, sessionId, computedValuesByGl, configuredStatusSections, null);
    }

    private void cacheWorksheetSectionOutputValues(
            WorksheetOrderedItem item,
            List<GlMaintenance> activeGls,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<Long, Map<String, Double>> computedValuesByGl,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        if (item == null || item.outputName == null || item.outputName.isBlank() || activeGls == null || activeGls.isEmpty()) {
            return;
        }

        String rawSource = item.source == null ? "" : item.source.trim();
        if (rawSource.isBlank()) {
            return;
        }

        for (GlMaintenance gl : activeGls) {
            Map<String, Double> computedValues = computedValuesByGl.computeIfAbsent(gl.getId(), key -> new HashMap<>());
            double value = resolveWorksheetSectionValue(rawSource, gl, reconDate, customBalances, sessionId, configuredStatusSections, branchContext);
            registerOutputValue(computedValues, item.outputName, value);
        }
    }

    private double resolveWorksheetSectionValue(
            String rawSource,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return resolveWorksheetSectionValue(rawSource, gl, reconDate, customBalances, sessionId, configuredStatusSections, null);
    }

    private double resolveWorksheetSectionValue(
            String rawSource,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        if (rawSource == null || rawSource.isBlank()) {
            return 0.0;
        }

        if (!rawSource.startsWith("section_merge::")) {
            return resolveValue(rawSource, gl, reconDate, customBalances, sessionId, configuredStatusSections, branchContext);
        }

        String mergedKeysRaw = rawSource.substring("section_merge::".length());
        return Arrays.stream(mergedKeysRaw.split("\\|\\|"))
                .map(String::trim)
                .filter(key -> !key.isBlank())
                .mapToDouble(key -> resolveValue(key, gl, reconDate, customBalances, sessionId, configuredStatusSections, branchContext))
                .sum();
    }

    private List<StatusDisplayColumn> stripDefaultHeaderColumns(List<StatusDisplayColumn> columns) {
        if (columns == null || columns.isEmpty()) {
            return columns;
        }
        List<StatusDisplayColumn> filtered = columns.stream()
                .filter(column -> {
                    String label = Objects.toString(column.label(), "").trim().toLowerCase(Locale.ROOT);
                    return !"statement date".equals(label);
                })
                .toList();
        return filtered.isEmpty() ? columns : filtered;
    }

    private String sanitizeWorksheetName(String rawName) {
        if (rawName == null) {
            return null;
        }
        String sanitized = rawName.trim().replaceAll("[\\\\/*\\[\\]:?]", "_");
        if (sanitized.isBlank()) {
            return null;
        }
        return sanitized.length() > 31 ? sanitized.substring(0, 31) : sanitized;
    }

    private String buildUniqueSheetName(String baseName, Set<String> usedNames) {
        if (!usedNames.contains(baseName)) {
            return baseName;
        }
        int suffix = 2;
        while (suffix < 1000) {
            String candidateSuffix = " (" + suffix + ")";
            int maxBaseLength = Math.max(1, 31 - candidateSuffix.length());
            String candidateBase = baseName.length() > maxBaseLength ? baseName.substring(0, maxBaseLength) : baseName;
            String candidate = candidateBase + candidateSuffix;
            if (!usedNames.contains(candidate)) {
                return candidate;
            }
            suffix++;
        }
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private int renderWorksheetSectionItem(
            Sheet sheet,
            int rowIdx,
            WorksheetOrderedItem item,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> combinedDisplayColumns,
            Long sessionId,
            long[] totalRenderedRecords,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return renderWorksheetSectionItem(
                sheet,
                rowIdx,
                item,
                activeGls,
                reconDate,
                styles,
                chargeTotalsByReconDate,
                combinedDisplayColumns,
                sessionId,
                totalRenderedRecords,
                configuredStatusSections,
                null
        );
    }

    private int resolveWorksheetSectionAmountColumn(
            WorksheetOrderedItem item,
            List<ConfiguredStatusSection> configuredStatusSections,
            List<StatusDisplayColumn> fallbackColumns
    ) {
        String source = item.source == null ? "" : item.source.trim();
        List<StatusDisplayColumn> columns = fallbackColumns;

        if (source.startsWith("section_merge::")) {
            List<String> statusKeys = Arrays.stream(source.substring("section_merge::".length()).split("\\|\\|"))
                    .map(String::trim)
                    .filter(key -> !key.isBlank())
                    .toList();
            columns = resolveMergedSectionDisplayColumns(statusKeys, configuredStatusSections, fallbackColumns);
        } else {
            ConfiguredStatusSection configured = findConfiguredStatusByWorksheetKey(source, configuredStatusSections);
            if (configured != null) {
                columns = resolveConfiguredSectionDisplayColumns(configured, fallbackColumns);
            }
        }

        if (columns != null) {
            for (int index = 0; index < columns.size(); index++) {
                if ("tranAmount".equalsIgnoreCase(columns.get(index).field())) {
                    return index;
                }
            }
        }
        return SUMMARY_DATA_START_COLUMN;
    }

    private int renderWorksheetSectionItem(
            Sheet sheet,
            int rowIdx,
            WorksheetOrderedItem item,
            List<GlMaintenance> activeGls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> combinedDisplayColumns,
            Long sessionId,
            long[] totalRenderedRecords,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        String rawSource = item.source == null ? "" : item.source.trim();
        if (!rawSource.startsWith("section_merge::")) {
            return renderCombinedConfiguredWorksheetSection(
                    sheet,
                    rowIdx,
                    rawSource,
                    activeGls,
                    reconDate,
                    styles,
                    chargeTotalsByReconDate,
                    combinedDisplayColumns,
                    sessionId,
                    totalRenderedRecords,
                    appendBranchSuffix(item.outputName, branchContext),
                    item.sortByTranAmount,
                    item.splitPerBranch && branchContext == null,
                    configuredStatusSections,
                    branchContext,
                    item.filterField,
                    item.filterMatchType,
                    item.filterValue
            );
        }

        String mergedKeysRaw = rawSource.substring("section_merge::".length());
        List<String> statusKeys = Arrays.stream(mergedKeysRaw.split("\\|\\|"))
                .map(String::trim)
                .filter(key -> !key.isBlank())
                .toList();

        if (statusKeys.isEmpty()) {
            return rowIdx;
        }

        List<StatusDisplayColumn> resolvedDisplayColumns = resolveMergedSectionDisplayColumns(statusKeys, configuredStatusSections, combinedDisplayColumns);
        List<Transactions> combinedTransactions = new ArrayList<>();
        List<Transactions> combinedCharges = new ArrayList<>();
        boolean useSignedAmounts = true;

        for (String statusKey : statusKeys) {
            ConfiguredStatusSection configured = findConfiguredStatusByWorksheetKey(statusKey, configuredStatusSections);
            StatusDescriptor descriptor = parseStatusKey(statusKey);
            String creditDebit = configured != null ? configured.creditDebit() : descriptor.creditDebit();
            if (creditDebit != null && !creditDebit.isBlank()) {
                useSignedAmounts = false;
            }
            for (GlMaintenance gl : activeGls) {
                List<Transactions> txs = configured != null
                        ? filterTransactionsByBranch(findStatusTransactions(configured, gl, reconDate, sessionId), branchContext)
                        : filterTransactionsByBranch(findTransactionsByStatus(
                        descriptor.baseStatus(),
                        gl,
                        reconDate,
                        descriptor.sourceType(),
                        sessionId,
                        descriptor.includesPending(),
                        descriptor.creditDebit()
                ), branchContext);
                txs = filterTransactionsByColumnValue(txs, item.filterField, item.filterMatchType, item.filterValue);
                combinedTransactions.addAll(txs);

                boolean includesCharges = configured != null ? configured.includeCharges() : descriptor.includesCharges();
                if (includesCharges) {
                    if (configured != null && configured.usesInlineCharges()) {
                        accumulateInlineChargeTotals(chargeTotalsByReconDate, txs, configured.inlineChargeField());
                    } else {
                        List<Transactions> charges = findRelatedChargesByRrns(
                                gl,
                                descriptor.sourceType(),
                                reconDate,
                                txs.stream().map(Transactions::getRrn).filter(Objects::nonNull).distinct().toList(),
                                sessionId
                        );
                        if (descriptor.creditDebit() != null) {
                            charges = filterTransactionsByCreditDebit(charges, descriptor.creditDebit());
                        }
                        combinedCharges.addAll(charges);
                    }
                }

            }

        }

        String title = appendBranchSuffix((item.outputName != null && !item.outputName.isBlank()) ? item.outputName : "Combined Section", branchContext);
        accumulateChargeTotals(chargeTotalsByReconDate, combinedCharges, useSignedAmounts);
        totalRenderedRecords[0] += combinedTransactions.size();
        if (item.splitPerBranch && branchContext == null && isBranchModule(activeGls)) {
            return writeStatusSectionsSplitPerBranch(
                    sheet,
                    rowIdx,
                    title,
                    combinedTransactions,
                    resolvedDisplayColumns,
                    styles,
                    useSignedAmounts,
                    reconDate,
                    item.sortByTranAmount
            );
        }
        if (item.sortByTranAmount) {
            combinedTransactions = sortTransactionsByAmountDesc(combinedTransactions);
        }
        return writeStatusSection(sheet, rowIdx, title, combinedTransactions, resolvedDisplayColumns, styles, useSignedAmounts, reconDate, !item.sortByTranAmount);
    }

    private int renderCombinedConfiguredWorksheetSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId,
            long[] totalRenderedRecords,
            String titleOverride,
            boolean sortByTranAmount,
            boolean splitPerBranch,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext,
            String filterField,
            String filterMatchType,
            String filterValue
    ) {
        ConfiguredStatusSection section = findConfiguredStatusByWorksheetKey(statusKey, configuredStatusSections);
        if (section == null) {
            if (statusKey != null && statusKey.startsWith("status_charge")) {
                log.warn("No configured section matched worksheet key '{}' — falling back to literal status lookup. " +
                                "Available section keys: {}", statusKey,
                        configuredStatusSections == null ? "[]" : configuredStatusSections.stream()
                                .map(this::buildConfiguredStatusSourceKey).toList());
            }
            return renderCombinedStatusSection(
                    sheet, rowIdx, statusKey, gls, reconDate, styles, chargeTotalsByReconDate, displayColumns, sessionId, totalRenderedRecords, titleOverride, sortByTranAmount, splitPerBranch, branchContext
            );
        }

        List<StatusDisplayColumn> resolvedDisplayColumns = resolveConfiguredSectionDisplayColumns(section, displayColumns);
        String title = (titleOverride != null && !titleOverride.isBlank())
                ? titleOverride
                : buildConfiguredStatusTitle(section, gls, reconDate, sessionId);

        List<Transactions> combinedTransactions = new ArrayList<>();
        List<Transactions> combinedCharges = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            List<Transactions> txs = filterTransactionsByBranch(findStatusTransactions(section, gl, reconDate, sessionId), branchContext);
            txs = filterTransactionsByColumnValue(txs, filterField, filterMatchType, filterValue);
            combinedTransactions.addAll(txs);
            if (section.includeCharges()) {
                if (section.usesInlineCharges()) {
                    accumulateInlineChargeTotals(chargeTotalsByReconDate, txs, section.inlineChargeField());
                } else {
                    List<Transactions> charges = findRelatedChargesByTransactions(gl, section.sourceType(), reconDate, txs, section.includePending(), sessionId);
                    if (section.creditDebit() != null) {
                        charges = filterTransactionsByCreditDebit(charges, section.creditDebit());
                    }
                    combinedCharges.addAll(charges);
                }
            }
        }

        boolean useSignedAmounts = section.creditDebit() == null || section.creditDebit().isBlank();
        accumulateChargeTotals(chargeTotalsByReconDate, combinedCharges, useSignedAmounts);
        totalRenderedRecords[0] += combinedTransactions.size();
        if (splitPerBranch && branchContext == null && isBranchModule(gls)) {
            return writeStatusSectionsSplitPerBranch(
                    sheet,
                    rowIdx,
                    title,
                    combinedTransactions,
                    resolvedDisplayColumns,
                    styles,
                    useSignedAmounts,
                    reconDate,
                    sortByTranAmount
            );
        }
        if (splitPerBranch && isBranchModule(gls)) {
            return writeStatusSectionsSplitPerBranch(
                    sheet,
                    rowIdx,
                    title,
                    combinedTransactions,
                    resolvedDisplayColumns,
                    styles,
                    useSignedAmounts,
                    reconDate,
                    sortByTranAmount
            );
        }
        if (sortByTranAmount) {
            combinedTransactions = sortTransactionsByAmountDesc(combinedTransactions);
        }
        return writeStatusSection(sheet, rowIdx, title, combinedTransactions, resolvedDisplayColumns, styles, useSignedAmounts, reconDate, !sortByTranAmount);
    }

    private List<StatusDisplayColumn> resolveMergedSectionDisplayColumns(
            List<String> statusKeys,
            List<ConfiguredStatusSection> configuredStatusSections,
            List<StatusDisplayColumn> fallbackColumns
    ) {
        if (statusKeys == null || statusKeys.isEmpty()) {
            return fallbackColumns;
        }

        ConfiguredStatusSection firstConfiguredSection = findConfiguredStatusByWorksheetKey(statusKeys.get(0), configuredStatusSections);
        return resolveConfiguredSectionDisplayColumns(firstConfiguredSection, fallbackColumns);
    }

    private ConfiguredStatusSection findConfiguredStatusByWorksheetKey(
            String statusKey,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        if (statusKey == null || statusKey.isBlank() || configuredStatusSections == null || configuredStatusSections.isEmpty()) {
            return null;
        }
        return configuredStatusSections.stream()
                .filter(section -> buildConfiguredStatusSourceKey(section).equals(statusKey))
                .findFirst()
                .orElse(null);
    }

    private String buildConfiguredStatusSourceKey(ConfiguredStatusSection section) {
        if (section == null) return "";
        String statusName = (section.statusName() == null ? "" : section.statusName()).toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", "_");
        String from = "charge".equals(statusName)
                ? slugifyForSourceKey(section.chargeBasisStatusId())
                : (section.sourceType() == null ? "" : section.sourceType().name().toLowerCase(Locale.ROOT));
        String pendingSegment = section.includePending() ? "_plus_pending" : "";
        String outstandingOnlySegment = section.includePending() && section.outstandingOnly() ? "_outstanding_only" : "";
        String chargesSegment = section.includeCharges() ? "_plus_charges" : "";
        String splitSegment = section.splitCreditsDebits() ? "_split_credits_debits" : "";
        String creditDebitSegment = (section.creditDebit() != null && !section.creditDebit().isBlank()) ? "_" + section.creditDebit().toLowerCase(Locale.ROOT) : "";
        return "status_" + statusName + pendingSegment + outstandingOnlySegment + chargesSegment + splitSegment + creditDebitSegment + "_" + from;
    }

    /** Normalizes a raw value */
    private String slugifyForSourceKey(String value) {
        String normalized = (value == null ? "" : value).trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        return normalized.isEmpty() ? "unset" : normalized;
    }

    private void backfillWorksheetChargeTotalsFromConfiguredStatuses(
            List<ConfiguredStatusSection> configuredStatusSections,
            List<GlMaintenance> gls,
            Date reconDate,
            Long sessionId,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate
    ) {
        if (configuredStatusSections == null || configuredStatusSections.isEmpty() || gls == null || gls.isEmpty()) {
            return;
        }

        for (ConfiguredStatusSection section : configuredStatusSections) {
            if (section == null || !section.includeCharges()) {
                continue;
            }

            for (GlMaintenance gl : gls) {
                List<Transactions> txs = findStatusTransactions(section, gl, reconDate, sessionId);
                if (section.usesInlineCharges()) {
                    accumulateInlineChargeTotals(chargeTotalsByReconDate, txs, section.inlineChargeField());
                    continue;
                }

                List<Transactions> charges = findRelatedChargesByTransactions(
                        gl,
                        section.sourceType(),
                        reconDate,
                        txs,
                        section.includePending(),
                        sessionId
                );
                if (section.creditDebit() != null) {
                    charges = filterTransactionsByCreditDebit(charges, section.creditDebit());
                }
                boolean useSignedAmounts = section.creditDebit() == null || section.creditDebit().isBlank();
                accumulateChargeTotals(chargeTotalsByReconDate, charges, useSignedAmounts);
            }
        }
    }



    private static final Map<String, Integer> COLUMN_WIDTH_BY_TRANSACTION_FIELD = buildColumnWidthsFromTransactionsEntity();

    private static Map<String, Integer> buildColumnWidthsFromTransactionsEntity() {
        Map<String, Integer> widths = new HashMap<>();
        for (java.lang.reflect.Field field : Transactions.class.getDeclaredFields()) {
            widths.put(field.getName().toLowerCase(Locale.ROOT), columnWidthForEntityField(field));
        }
        for (String field : List.of(
                "narration",
                "remarks",
                "tranremarks",
                "tranparticular",
                "tranparticular2",
                "transactionparticular",
                "transactionparticular2"
        )) {
            widths.put(field, SUMMARY_NARRATIVE_COLUMN_WIDTH);
        }
        return widths;
    }

    private static int columnWidthForEntityField(java.lang.reflect.Field field) {
        jakarta.persistence.Column column = field.getAnnotation(jakarta.persistence.Column.class);
        if (column != null && column.columnDefinition() != null
                && column.columnDefinition().toUpperCase(Locale.ROOT).contains("TEXT")) {
            return SUMMARY_LONG_TEXT_COLUMN_WIDTH;
        }
        Class<?> type = field.getType();
        if (Number.class.isAssignableFrom(type)) {
            return SUMMARY_AMOUNT_COLUMN_WIDTH;
        }
        if (Date.class.isAssignableFrom(type) || java.time.temporal.Temporal.class.isAssignableFrom(type)) {
            return SUMMARY_DATE_COLUMN_WIDTH;
        }
        if (String.class.equals(type)) {
            return SUMMARY_TEXT_COLUMN_WIDTH;
        }
        return SUMMARY_DEFAULT_COLUMN_WIDTH;
    }

    protected void applyStatusColumnWidths(Sheet sheet, List<StatusDisplayColumn> columns) {
        for (int colIdx = 0; colIdx < columns.size(); colIdx++) {
            StatusDisplayColumn column = columns.get(colIdx);
            int fieldWidth = COLUMN_WIDTH_BY_TRANSACTION_FIELD.getOrDefault(
                    column.field() == null ? "" : column.field().toLowerCase(Locale.ROOT),
                    SUMMARY_DEFAULT_COLUMN_WIDTH);
            if (isNarrativeColumn(column.field(), column.label())) {
                fieldWidth = Math.max(fieldWidth, SUMMARY_NARRATIVE_COLUMN_WIDTH);
            }
            int labelWidth = (Objects.toString(column.label(), "").length() + 2) * 256;
            ensureColumnWidth(sheet, colIdx, Math.max(fieldWidth, labelWidth));
        }
    }

    private boolean isNarrativeColumn(String field, String label) {
        String normalizedField = Objects.toString(field, "")
                .replaceAll("[^A-Za-z0-9]", "")
                .toLowerCase(Locale.ROOT);
        String normalizedLabel = Objects.toString(label, "")
                .replaceAll("[^A-Za-z0-9]", "")
                .toLowerCase(Locale.ROOT);

        return Set.of(
                "narration",
                "remarks",
                "tranremarks",
                "tranparticular",
                "tranparticular2",
                "transactionparticular",
                "transactionparticular2"
        ).contains(normalizedField) || Set.of(
                "narration",
                "remarks",
                "transactionparticular",
                "transactionparticular2"
        ).contains(normalizedLabel);
    }

    /** Same per-field sizing as applyStatusColumnWidths, shifted one column right — the
     * movement sheet has a leading "Type" column (Debit/Movement/Difference) that normal
     * status sections don't, so column 0 there isn't a StatusDisplayColumn at all. */
    private void applyMovementSheetColumnWidths(Sheet sheet, List<StatusDisplayColumn> columns) {
        ensureColumnWidth(sheet, 0, ("Difference".length() + 2) * 256);
        for (int colIdx = 0; colIdx < columns.size(); colIdx++) {
            StatusDisplayColumn column = columns.get(colIdx);
            int fieldWidth = COLUMN_WIDTH_BY_TRANSACTION_FIELD.getOrDefault(
                    column.field() == null ? "" : column.field().toLowerCase(Locale.ROOT),
                    SUMMARY_DEFAULT_COLUMN_WIDTH);
            if (isNarrativeColumn(column.field(), column.label())) {
                fieldWidth = Math.max(fieldWidth, SUMMARY_NARRATIVE_COLUMN_WIDTH);
            }
            int labelWidth = (Objects.toString(column.label(), "").length() + 2) * 256;
            ensureColumnWidth(sheet, colIdx + 1, Math.max(fieldWidth, labelWidth));
        }
    }

    /** Only ever widens a column, so sections sharing a column index keep the widest need. */
    private void ensureColumnWidth(Sheet sheet, int colIdx, int width) {
        if (sheet.getColumnWidth(colIdx) < width) {
            sheet.setColumnWidth(colIdx, width);
        }
    }

    /** Vertical grids: column 0 = GL number, column 1 = GL name, the rest sized off their labels. */
    private void applyVerticalGridColumnWidths(Sheet sheet, List<String> headerLabels) {
        ensureColumnWidth(sheet, 0, SUMMARY_GL_NUMBER_COLUMN_WIDTH);
        ensureColumnWidth(sheet, 1, SUMMARY_GL_NAME_COLUMN_WIDTH);
        for (int colIdx = 2; colIdx < headerLabels.size(); colIdx++) {
            int labelWidth = (Objects.toString(headerLabels.get(colIdx), "").length() + 2) * 256;
            ensureColumnWidth(sheet, colIdx, Math.max(SUMMARY_DEFAULT_COLUMN_WIDTH, labelWidth));
        }
    }

    private String resolveWorksheetLabel(WorksheetOrderedItem item, List<GlMaintenance> gls, Date reconDate, Long sessionId) {
        return resolveWorksheetLabel(item, gls, reconDate, sessionId, null);
    }

    private String resolveWorksheetLabel(WorksheetOrderedItem item, List<GlMaintenance> gls, Date reconDate, Long sessionId, BranchRenderContext branchContext) {
        if (item.outputName != null && !item.outputName.isBlank()) {
            return appendBranchSuffix(item.outputName, branchContext);
        }
        if (isCalculatedWorksheetKind(item.kind)) {
            return "";
        }
        GlMaintenance gl = gls.isEmpty() ? null : gls.get(0);
        return appendBranchSuffix(resolveLabel(item.source, gl, reconDate, sessionId), branchContext);
    }

    private double evaluateWorksheetCalculationValue(
            WorksheetOrderedItem item,
            Map<String, Map<String, Object>> calculationMap,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return evaluateWorksheetCalculationValue(item, calculationMap, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, null);
    }

    private double evaluateWorksheetCalculationValue(
            WorksheetOrderedItem item,
            Map<String, Map<String, Object>> calculationMap,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        if (item.outputName == null) {
            return 0.0;
        }
        Map<String, Object> calculation = lookupByOutputName(calculationMap, item.outputName);
        if (calculation == null) {
            if ("derived".equalsIgnoreCase(item.kind) && item.source != null && !item.source.isBlank()) {
                double derivedValue = evaluateDerivedSourceValue(item.source, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, branchContext);
                registerOutputValue(computedValues, item.outputName, derivedValue);
                return derivedValue;
            }
            double fallbackValue = getOutputValue(computedValues, item.outputName);
            log.info("Worksheet calc fallback value used: outputName='{}', gl='{}', value={}",
                    item.outputName,
                    gl != null ? gl.getGlNumber() : "N/A",
                    toPlainNumberString(fallbackValue)
            );
            return fallbackValue;
        }
        Object expressionObj = calculation.get("expression");
        if (!(expressionObj instanceof Map<?, ?> rawExpression)) {
            return 0.0;
        }

        double value = evaluateWorksheetExpressionGroup(
                (Map<String, Object>) rawExpression,
                gl,
                reconDate,
                customBalances,
                sessionId,
                computedValues,
                configuredStatusSections,
                branchContext
        );
        registerOutputValue(computedValues, item.outputName, value);
        log.info("Worksheet calc computed: outputName='{}', gl='{}', value={}",
                item.outputName,
                gl != null ? gl.getGlNumber() : "N/A",
                toPlainNumberString(value)
        );
        return value;
    }

    @SuppressWarnings("unchecked")
    private String buildWorksheetExcelFormula(
            WorksheetOrderedItem item,
            Map<String, Map<String, Object>> calculationMap,
            Map<String, OutputCellRef> outputCellByName
    ) {
        if (item.outputName == null || item.outputName.isBlank()) {
            return null;
        }
        Map<String, Object> calculation = lookupByOutputName(calculationMap, item.outputName);
        if (calculation == null) {
            if ("derived".equalsIgnoreCase(item.kind)) {
                return buildDerivedExcelFormula(item.source, outputCellByName);
            }
            return null;
        }
        Object expressionObj = calculation.get("expression");
        if (!(expressionObj instanceof Map<?, ?> rawExpression)) {
            return null;
        }
        String rendered = renderWorksheetFormulaGroup((Map<String, Object>) rawExpression, outputCellByName);
        if (rendered == null || rendered.isBlank()) {
            return null;
        }
        return rendered.startsWith("=") ? rendered.substring(1) : rendered;
    }

    @SuppressWarnings("unchecked")
    private String renderWorksheetFormulaGroup(
            Map<String, Object> group,
            Map<String, OutputCellRef> outputCellByName
    ) {
        List<?> items = group.get("items") instanceof List<?> list ? list : Collections.emptyList();
        StringBuilder expression = new StringBuilder();
        String pendingOperator = null;

        for (Object itemObj : items) {
            if (!(itemObj instanceof Map<?, ?> rawItem)) {
                continue;
            }
            Map<String, Object> item = (Map<String, Object>) rawItem;
            String type = Objects.toString(item.get("type"), "");

            if ("operator".equalsIgnoreCase(type)) {
                pendingOperator = toExcelOperator(Objects.toString(item.get("operator"), ""));
                continue;
            }

            String operand;
            if ("group".equalsIgnoreCase(type)) {
                operand = renderWorksheetFormulaGroup(item, outputCellByName);
            } else if ("source".equalsIgnoreCase(type)) {
                String sourceKey = Objects.toString(item.get("source"), "").trim();
                OutputCellRef cellRef = getOutputCell(outputCellByName, sourceKey);
                if (cellRef != null) {
                    operand = cellRef.excelAddress();
                } else {
                    Double numericLiteral = parseNumericLiteral(sourceKey);
                    if (numericLiteral != null) {
                        operand = toPlainNumberString(numericLiteral);
                    } else {
                        return null;
                    }
                }
            } else {
                continue;
            }

            if (operand == null || operand.isBlank()) {
                return null;
            }

            if (expression.isEmpty()) {
                expression.append(operand);
                continue;
            }

            if (pendingOperator == null || pendingOperator.isBlank()) {
                return null;
            }

            expression.append(pendingOperator).append(operand);
            pendingOperator = null;
        }

        if (expression.isEmpty()) {
            return null;
        }
        return "(" + expression + ")";
    }

    @SuppressWarnings("unchecked")
    private double evaluateWorksheetExpressionGroup(
            Map<String, Object> group,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return evaluateWorksheetExpressionGroup(group, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, null);
    }

    private double evaluateWorksheetExpressionGroup(
            Map<String, Object> group,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        List<?> items = group.get("items") instanceof List<?> list ? list : Collections.emptyList();
        String pendingOperator = null;
        Double value = null;

        for (Object itemObj : items) {
            if (!(itemObj instanceof Map<?, ?> rawItem)) {
                continue;
            }
            Map<String, Object> item = (Map<String, Object>) rawItem;
            String type = Objects.toString(item.get("type"), "");

            if ("operator".equalsIgnoreCase(type)) {
                pendingOperator = toExcelOperator(Objects.toString(item.get("operator"), ""));
                log.info("Worksheet calc operator set: operator='{}'", pendingOperator);
                continue;
            }

            double nextValue;
            if ("group".equalsIgnoreCase(type)) {
                nextValue = evaluateWorksheetExpressionGroup(item, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, branchContext);
            } else if ("source".equalsIgnoreCase(type)) {
                String sourceKey = Objects.toString(item.get("source"), "");
                Double computed = findOutputValue(computedValues, sourceKey);
                if (computed != null) {
                    nextValue = computed;
                    log.info("Worksheet calc source resolved from computed cache: source='{}', value={}", sourceKey, toPlainNumberString(nextValue));
                } else {
                    nextValue = resolveValue(sourceKey, gl, reconDate, customBalances, sessionId, configuredStatusSections, branchContext);
                    log.info("Worksheet calc source resolved from source key: source='{}', value={}", sourceKey, toPlainNumberString(nextValue));
                }
            } else {
                continue;
            }

            if (value == null) {
                value = nextValue;
                log.info("Worksheet calc running initialized: value={}", toPlainNumberString(value));
                continue;
            }

            if (pendingOperator == null) {
                continue;
            }

            double left = value;
            value = applyOperator(value, nextValue, pendingOperator);
            log.info("Worksheet calc operation applied: {} {} {} = {}",
                    toPlainNumberString(left),
                    pendingOperator,
                    toPlainNumberString(nextValue),
                    toPlainNumberString(value)
            );
        }

        log.info("Worksheet calc group final value: {}", toPlainNumberString(value == null ? 0.0 : value));
        return value == null ? 0.0 : value;
    }

    private String toPlainNumberString(double value) {
        return BigDecimal.valueOf(normalizeSummaryValue(value)).stripTrailingZeros().toPlainString();
    }

    private Double parseNumericLiteral(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isEmpty() || !normalized.matches("[-+]?\\d+(?:\\.\\d+)?")) {
            return null;
        }
        try {
            return Double.parseDouble(normalized);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private boolean isCalculatedWorksheetKind(String kind) {
        return "formula".equalsIgnoreCase(kind) || "derived".equalsIgnoreCase(kind);
    }

    /** Governs the variance/calculation cell highlight only. */
    private boolean isCalculationHighlightWorksheetKind(String kind) {
        return "formula".equalsIgnoreCase(kind);
    }

    /** Branch-split calculations flip to a red alert style once their magnitude reaches 1 (>= 1 or <= -1) */
    private CellStyle resolveCalculationCellStyle(String kind, double value, BranchRenderContext branchContext, SummaryExcelStyles styles) {
        if (!isCalculationHighlightWorksheetKind(kind)) {
            return styles.summaryAmount;
        }
        if (branchContext != null && Math.abs(value) >= 1) {
            return styles.summaryVarianceAlert;
        }
        return styles.summaryVariance;
    }

    private double evaluateDerivedSourceValue(
            String rawDerivedSource,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return evaluateDerivedSourceValue(rawDerivedSource, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, null);
    }

    private double evaluateDerivedSourceValue(
            String rawDerivedSource,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        List<DerivedSourceSegment> segments = decodeDerivedSourceSegments(rawDerivedSource);
        if (segments.isEmpty()) {
            return 0.0;
        }

        double total = resolveDerivedTokenValue(segments.get(0).source(), gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, branchContext);
        for (int index = 1; index < segments.size(); index++) {
            DerivedSourceSegment segment = segments.get(index);
            double rightValue = resolveDerivedTokenValue(segment.source(), gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, branchContext);
            total = applyOperator(total, rightValue, toExcelOperator(segment.operator()));
        }
        return total;
    }

    private String buildDerivedExcelFormula(String rawDerivedSource, Map<String, OutputCellRef> outputCellByName) {
        List<DerivedSourceSegment> segments = decodeDerivedSourceSegments(rawDerivedSource);
        if (segments.isEmpty()) {
            return null;
        }

        StringBuilder expression = new StringBuilder();
        for (int index = 0; index < segments.size(); index++) {
            DerivedSourceSegment segment = segments.get(index);
            String operand = resolveDerivedOperandFormula(segment.source(), outputCellByName);
            if (operand == null || operand.isBlank()) {
                return null;
            }

            if (index == 0) {
                expression.append(operand);
            } else {
                expression.append(toExcelOperator(segment.operator())).append(operand);
            }
        }

        return expression.isEmpty() ? null : expression.toString();
    }

    private double resolveDerivedTokenValue(
            String tokenSource,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return resolveDerivedTokenValue(tokenSource, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections, null);
    }

    private double resolveDerivedTokenValue(
            String tokenSource,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        Double cachedValue = findOutputValue(computedValues, tokenSource);
        if (cachedValue != null) {
            return cachedValue;
        }
        return resolveValue(tokenSource, gl, reconDate, customBalances, sessionId, configuredStatusSections, branchContext);
    }

    private String resolveDerivedOperandFormula(String tokenSource, Map<String, OutputCellRef> outputCellByName) {
        OutputCellRef cellRef = getOutputCell(outputCellByName, tokenSource);
        if (cellRef != null) {
            return cellRef.excelAddress();
        }
        Double literal = parseNumericLiteral(tokenSource);
        if (literal != null) {
            return toPlainNumberString(literal);
        }
        return null;
    }

    private List<DerivedSourceSegment> decodeDerivedSourceSegments(String rawDerivedSource) {
        if (rawDerivedSource == null) {
            return Collections.emptyList();
        }
        String raw = rawDerivedSource.trim();
        if (raw.isBlank() || !raw.startsWith("derived::")) {
            return Collections.emptyList();
        }

        String payload = raw.substring("derived::".length());
        if (payload.isBlank()) {
            return Collections.emptyList();
        }

        List<DerivedSourceSegment> segments = new ArrayList<>();
        String pendingOperator = "plus";
        String[] tokens = payload.split("\\|\\|");
        for (String token : tokens) {
            if (token == null || token.isBlank()) {
                continue;
            }

            String trimmed = token.trim();
            if (trimmed.startsWith("op=")) {
                String decodedOp = decodeDerivedToken(trimmed.substring("op=".length()));
                if (!isSupportedDerivedOperator(decodedOp)) {
                    return Collections.emptyList();
                }
                pendingOperator = decodedOp;
                continue;
            }

            if (trimmed.startsWith("value=")) {
                String decodedSource = decodeDerivedToken(trimmed.substring("value=".length()));
                if (decodedSource == null || decodedSource.isBlank()) {
                    return Collections.emptyList();
                }
                segments.add(new DerivedSourceSegment(decodedSource, segments.isEmpty() ? "plus" : pendingOperator));
                pendingOperator = "plus";
            }
        }

        return segments;
    }

    private String decodeDerivedToken(String encoded) {
        try {
            return java.net.URLDecoder.decode(encoded, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception exception) {
            return null;
        }
    }

    private boolean isSupportedDerivedOperator(String operator) {
        return "plus".equals(operator) || "minus".equals(operator) || "multiple".equals(operator) || "divide".equals(operator);
    }

    private List<WorksheetOrderedItem> extractWorksheetOrderedItems(Map<String, Object> tree) {
        if (tree == null) {
            return Collections.emptyList();
        }
        Object sheetObj = tree.get("sheet");
        if (!(sheetObj instanceof Map<?, ?> sheet)) {
            return Collections.emptyList();
        }
        List<WorksheetOrderedItem> items = new ArrayList<>();
        Object sheetsObj = sheet.get("sheets");
        if (sheetsObj instanceof List<?> rawSheets && !rawSheets.isEmpty()) {
            int sheetIndex = 0;
            for (Object rawSheetObj : rawSheets) {
                if (!(rawSheetObj instanceof Map<?, ?> rawSheet)) {
                    sheetIndex++;
                    continue;
                }
                String tabName = Objects.toString(rawSheet.get("name"), "").trim();
                Object rawCellsObj = rawSheet.get("cells");
                if (rawCellsObj instanceof Map<?, ?> rawCells) {
                    parseWorksheetCellsIntoItems(rawCells, items, sheetIndex, tabName, true);
                }
                sheetIndex++;
            }
        } else {
            Object cellsObj = sheet.get("cells");
            if (cellsObj instanceof Map<?, ?> rawCells) {
                parseWorksheetCellsIntoItems(rawCells, items, 0, "", false);
            }
        }

        items.sort(Comparator.comparingInt((WorksheetOrderedItem item) -> item.row).thenComparingInt(item -> item.col));
        return items;
    }

    private void parseWorksheetCellsIntoItems(
            Map<?, ?> rawCells,
            List<WorksheetOrderedItem> items,
            int sheetIndex,
            String tabName,
            boolean useTabbedSheetNames
    ) {
        for (Map.Entry<?, ?> entry : rawCells.entrySet()) {
            String address = Objects.toString(entry.getKey(), "");
            if (!(entry.getValue() instanceof Map<?, ?> cell)) {
                continue;
            }
            String kind = Objects.toString(cell.get("kind"), "");
            String source = Objects.toString(cell.get("source"), "").trim();
            String outputName = Objects.toString(cell.get("outputName"), "").trim();
            String explicitSheetName = Objects.toString(cell.get("sheetName"), "").trim();
            String derivedSheetName = sheetIndex > 0 ? tabName : "";
            String sheetName = useTabbedSheetNames
                    ? derivedSheetName
                    : (!explicitSheetName.isBlank() ? explicitSheetName : derivedSheetName);
            boolean sortByTranAmount = Boolean.parseBoolean(Objects.toString(cell.get("sortByTranAmount"), "false"));
            boolean splitPerBranch = Boolean.parseBoolean(Objects.toString(cell.get("splitPerBranch"), "false"));
            String branchSplitGroupId = Objects.toString(cell.get("branchSplitGroupId"), "").trim();
            if (branchSplitGroupId.isBlank() && splitPerBranch) {
                branchSplitGroupId = "legacy_branch_split_" + address;
            }

            if ("section".equalsIgnoreCase(kind)) {
                if (!source.isBlank()) {
                    String filterField = Objects.toString(cell.get("filterField"), "").trim();
                    String filterMatchType = Objects.toString(cell.get("filterMatchType"), "").trim();
                    String filterValue = Objects.toString(cell.get("filterValue"), "").trim();
                    items.add(new WorksheetOrderedItem(address, kind, source, null, outputName, sheetName, sortByTranAmount, splitPerBranch, branchSplitGroupId,
                            filterField.isBlank() ? null : filterField,
                            filterMatchType.isBlank() ? null : filterMatchType,
                            filterValue.isBlank() ? null : filterValue));
                }
                continue;
            }
            if ("source".equalsIgnoreCase(kind)) {
                if (!source.isBlank()) {
                    items.add(new WorksheetOrderedItem(address, kind, source, null, outputName, sheetName, false, false, branchSplitGroupId));
                }
                continue;
            }
            if ("formula".equalsIgnoreCase(kind)) {
                if (!outputName.isBlank()) {
                    items.add(new WorksheetOrderedItem(address, kind, null, Objects.toString(cell.get("formula"), ""), outputName, sheetName, false, false, branchSplitGroupId));
                }
                continue;
            }
            if ("derived".equalsIgnoreCase(kind)) {
                if (!source.isBlank() && !outputName.isBlank()) {
                    items.add(new WorksheetOrderedItem(address, kind, source, null, outputName, sheetName, false, false, branchSplitGroupId));
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Map<String, Object>> extractCalculationMap(Map<String, Object> tree) {
        if (tree == null) {
            return Collections.emptyMap();
        }
        Object calculationsObj = tree.get("calculations");
        if (!(calculationsObj instanceof List<?> calculations)) {
            return Collections.emptyMap();
        }
        Map<String, Map<String, Object>> map = new HashMap<>();
        for (Object calculationObj : calculations) {
            if (!(calculationObj instanceof Map<?, ?> rawCalculation)) {
                continue;
            }
            Map<String, Object> calculation = (Map<String, Object>) rawCalculation;
            String name = Objects.toString(calculation.get("computed_name"), "").trim();
            if (!name.isBlank()) {
                map.put(name, calculation);
                map.put(outputReferenceKey(name), calculation);
            }
        }
        return map;
    }

    private void registerOutputValue(Map<String, Double> target, String outputName, double value) {
        if (outputName == null || outputName.isBlank()) return;
        target.put(outputName, value);
        target.put(outputReferenceKey(outputName), value);
    }

    private Double findOutputValue(Map<String, Double> target, String sourceKey) {
        if (target.containsKey(sourceKey)) {
            return target.getOrDefault(sourceKey, 0.0);
        }
        String normalized = outputReferenceKey(sourceKey);
        return target.containsKey(normalized) ? target.getOrDefault(normalized, 0.0) : null;
    }

    private double getOutputValue(Map<String, Double> target, String outputName) {
        Double value = findOutputValue(target, outputName);
        return value == null ? 0.0 : value;
    }


    private void registerOutputCell(Map<String, OutputCellRef> target, String outputName, int rowNumber, int columnIndex) {
        if (outputName == null || outputName.isBlank()) return;
        OutputCellRef ref = new OutputCellRef(rowNumber, columnIndex);
        target.put(outputName, ref);
        target.put(outputReferenceKey(outputName), ref);
    }

    private OutputCellRef getOutputCell(Map<String, OutputCellRef> target, String sourceKey) {
        OutputCellRef direct = target.get(sourceKey);
        if (direct != null) {
            return direct;
        }
        return target.get(outputReferenceKey(sourceKey));
    }

    private <T> T lookupByOutputName(Map<String, T> map, String outputName) {
        if (outputName == null) return null;
        T direct = map.get(outputName);
        if (direct != null) {
            return direct;
        }
        return map.get(outputReferenceKey(outputName));
    }

    private String outputReferenceKey(String outputName) {
        if (outputName == null) return "";
        String normalized = outputName.trim();
        if (normalized.isEmpty()) return "";
        return normalized.startsWith("out::") ? normalized : "out::" + normalized;
    }

    private List<SummaryMetricCell> extractSummaryMetricCells(Sheet sheet, int startRowInclusive, int endRowExclusive) {
        List<SummaryMetricCell> metrics = new ArrayList<>();

        for (int rowIndex = startRowInclusive; rowIndex < endRowExclusive; rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row == null) {
                continue;
            }

            Cell labelCell = row.getCell(0);
            Cell valueCell = row.getCell(SUMMARY_AMOUNT_COLUMN);
            if (labelCell == null || valueCell == null) {
                continue;
            }

            String label = labelCell.toString();
            if (label == null || label.isBlank()) {
                continue;
            }

            double value = switch (valueCell.getCellType()) {
                case NUMERIC -> valueCell.getNumericCellValue();
                case FORMULA -> valueCell.getNumericCellValue();
                default -> 0.0;
            };
            metrics.add(new SummaryMetricCell(label, value, valueCell.getCellStyle()));
        }

        return metrics;
    }

    private int renderHeaderSection(
            Sheet sheet,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            String headerConfigJson,
            String headerOrientation,
            String branchNameHeaderLabel
    ) {
        Row dateRow = sheet.createRow(1);
        dateRow.setHeightInPoints(26);
        createCell(dateRow, SUMMARY_HEADER_LABEL_START_COLUMN, "STATEMENT DATE", styles.headerLabel);
        mergeSummaryLabelColumns(sheet, dateRow);
        createCell(dateRow, SUMMARY_DATA_START_COLUMN, new SimpleDateFormat("dd/MM/yyyy").format(reconDate), styles.headerValue);


        if(branchNameHeaderLabel != null){
            Row branchRow = sheet.createRow(2);
            branchRow.setHeightInPoints(26);
            createCell(branchRow, SUMMARY_HEADER_LABEL_START_COLUMN, "BRANCH", styles.headerLabel);
            mergeSummaryLabelColumns(sheet, branchRow);
            createCell(branchRow, SUMMARY_DATA_START_COLUMN, branchNameHeaderLabel, styles.headerValue);
        }

        String orientation = headerOrientation == null ? "HORIZONTAL" : headerOrientation.trim().toUpperCase(Locale.ROOT);
        if ("VERTICAL".equals(orientation)) {
            return renderVerticalHeaderRows(sheet, 3, gls, reconDate, headerConfigJson, styles);
        }
        return renderHorizontalHeaderRows(sheet, 3, gls, reconDate, headerConfigJson, styles);
    }

    private boolean isVerticalHeader(String headerOrientation) {
        return headerOrientation != null && "VERTICAL".equalsIgnoreCase(headerOrientation.trim());
    }

    private List<WorksheetOrderedItem> extractWorksheetPrefaceItems(List<WorksheetOrderedItem> orderedItems) {
        if (orderedItems == null || orderedItems.isEmpty()) {
            return List.of();
        }
        int firstSectionIndex = 0;
        while (firstSectionIndex < orderedItems.size()) {
            WorksheetOrderedItem item = orderedItems.get(firstSectionIndex);
            if ("section".equalsIgnoreCase(item.kind)) {
                break;
            }
            firstSectionIndex++;
        }
        if (firstSectionIndex == 0) {
            return List.of();
        }
        return orderedItems.subList(0, firstSectionIndex);
    }

    private int renderVerticalWorksheetHeaderWithPreface(
            Sheet sheet,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            String headerConfigJson,
            List<WorksheetOrderedItem> prefaceItems,
            Map<String, Map<String, Object>> calculationMap,
            String customBalances,
            Long sessionId,
            Map<Long, Map<String, Double>> computedValuesByGl,
            Map<Long, Map<String, OutputCellRef>> outputCellsByGl,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        Row dateRow = sheet.createRow(1);
        dateRow.setHeightInPoints(26);
        createCell(dateRow, SUMMARY_HEADER_LABEL_START_COLUMN, "STATEMENT DATE", styles.headerLabel);
        mergeSummaryLabelColumns(sheet, dateRow);
        createCell(dateRow, SUMMARY_DATA_START_COLUMN, new SimpleDateFormat("dd/MM/yyyy").format(reconDate), styles.headerValue);

        List<HeaderRowConfig> headerRows = parseHeaderRows(headerConfigJson);
        List<String> headerLabels = new ArrayList<>();
        headerLabels.add("GL NO");
        headerLabels.add("GL NAME");
        for (HeaderRowConfig rowConfig : headerRows) {
            headerLabels.add(rowConfig.label());
        }
        for (WorksheetOrderedItem item : prefaceItems) {
            String label = resolveWorksheetLabel(item, gls, reconDate, sessionId);
            headerLabels.add(label);
        }

        int startRow = 2;
        Row headerRow = sheet.createRow(startRow);
        headerRow.setHeightInPoints(24);
        for (int colIdx = 0; colIdx < headerLabels.size(); colIdx++) {
            createCell(headerRow, colIdx, headerLabels.get(colIdx), styles.headerLabel);
        }
        applyVerticalGridColumnWidths(sheet, headerLabels);

        int rowIdx = startRow + 1;
        for (GlMaintenance gl : gls) {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(24);

            int colIdx = 0;
            createCell(row, colIdx++, gl.getGlNumber(), styles.headerValue);
            createCell(row, colIdx++, gl.getGlName(), styles.headerValue);

            for (HeaderRowConfig rowConfig : headerRows) {
                Object value = resolveHeaderValue(rowConfig, gl, reconDate);
                createCell(row, colIdx++, Objects.toString(value, ""), styles.headerValue);
            }

            Map<String, Double> computedValues = computedValuesByGl.computeIfAbsent(gl.getId(), key -> new HashMap<>());
            Map<String, OutputCellRef> outputCells = outputCellsByGl.computeIfAbsent(gl.getId(), key -> new HashMap<>());
            int currentExcelRow = row.getRowNum() + 1;
            for (WorksheetOrderedItem item : prefaceItems) {
                double value;
                if (isCalculatedWorksheetKind(item.kind)) {
                    value = evaluateWorksheetCalculationValue(item, calculationMap, gl, reconDate, customBalances, sessionId, computedValues, configuredStatusSections);
                } else {
                    Double cachedValue = findOutputValue(computedValues, item.source);
                    if (cachedValue != null) {
                        value = cachedValue;
                    } else {
                        value = resolveValue(item.source, gl, reconDate, customBalances, sessionId, configuredStatusSections);
                    }
                    computedValues.put(item.source, value);
                }

                if (item.outputName != null && !item.outputName.isBlank()) {
                    registerOutputValue(computedValues, item.outputName, value);
                }

                int valueColumnIndex = colIdx++;
                Cell cell = row.createCell(valueColumnIndex);
                if (isCalculatedWorksheetKind(item.kind)) {
                    String excelFormula = buildWorksheetExcelFormula(item, calculationMap, outputCells);
                    if (excelFormula != null && !excelFormula.isBlank()) {
                        cell.setCellFormula(excelFormula);
                    }
                    cell.setCellValue(normalizeSummaryValue(value));
                    cell.setCellStyle(isCalculationHighlightWorksheetKind(item.kind) ? styles.summaryVariance : styles.summaryAmount);
                } else {
                    cell.setCellValue(normalizeSummaryValue(value));
                    cell.setCellStyle(styles.summaryAmount);
                }

                if (item.outputName != null && !item.outputName.isBlank()) {
                    registerOutputCell(outputCells, item.outputName, currentExcelRow, valueColumnIndex);
                }
            }
        }

        return rowIdx + 1;
    }

    private int renderHorizontalHeaderRows(
            Sheet sheet,
            int startRow,
            List<GlMaintenance> gls,
            Date reconDate,
            String headerConfigJson,
            SummaryExcelStyles styles
    ) {
        Row glNoLabelRow = sheet.createRow(startRow);
        glNoLabelRow.setHeightInPoints(26);
        createCell(glNoLabelRow, SUMMARY_HEADER_LABEL_START_COLUMN, "GL NO", styles.headerLabel);
        mergeSummaryLabelColumns(sheet, glNoLabelRow);

        Row glNameLabelRow = sheet.createRow(startRow + 1);
        glNameLabelRow.setHeightInPoints(26);
        createCell(glNameLabelRow, SUMMARY_HEADER_LABEL_START_COLUMN, "GL NAME", styles.headerLabel);
        mergeSummaryLabelColumns(sheet, glNameLabelRow);

        for (int index = 0; index < gls.size(); index++) {
            int columnIndex = SUMMARY_DATA_START_COLUMN + index;
            GlMaintenance gl = gls.get(index);
            createCell(glNoLabelRow, columnIndex, gl.getGlNumber(), styles.headerValue);
            createCell(glNameLabelRow, columnIndex, gl.getGlName(), styles.headerValue);
        }

        for (int index = 0; index < gls.size(); index++) {
            ensureColumnWidth(sheet, SUMMARY_DATA_START_COLUMN + index, SUMMARY_AMOUNT_COLUMN_WIDTH);
        }

        int headerRows = renderCustomHeaderRows(sheet, startRow + 2, gls, reconDate, headerConfigJson, styles);
        int metricStartRow = startRow + 2 + headerRows + 1;
        return metricStartRow;
    }

    private int renderVerticalHeaderRows(
            Sheet sheet,
            int startRow,
            List<GlMaintenance> gls,
            Date reconDate,
            String headerConfigJson,
            SummaryExcelStyles styles
    ) {
        List<HeaderRowConfig> headerRows = parseHeaderRows(headerConfigJson);
        List<HeaderRowConfig> combined = new ArrayList<>();
        combined.add(new HeaderRowConfig("GL NO", "field", "", "glNumber", ""));
        combined.add(new HeaderRowConfig("GL NAME", "field", "", "glName", ""));
        combined.addAll(headerRows);

        Row headerRow = sheet.createRow(startRow);
        headerRow.setHeightInPoints(24);
        for (int colIdx = 0; colIdx < combined.size(); colIdx++) {
            createCell(headerRow, colIdx, combined.get(colIdx).label(), styles.headerLabel);
        }
        applyVerticalGridColumnWidths(sheet, combined.stream().map(HeaderRowConfig::label).toList());

        int rowIdx = startRow + 1;
        for (GlMaintenance gl : gls) {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(24);
            for (int colIdx = 0; colIdx < combined.size(); colIdx++) {
                HeaderRowConfig config = combined.get(colIdx);
                Object value = resolveHeaderValue(config, gl, reconDate);
                createCell(row, colIdx, Objects.toString(value, ""), styles.headerValue);
            }
        }

        return rowIdx + 1;
    }

    private int renderCustomHeaderRows(
            Sheet sheet,
            int startRow,
            List<GlMaintenance> gls,
            Date reconDate,
            String headerConfigJson,
            SummaryExcelStyles styles
    ) {
        List<HeaderRowConfig> headerRows = parseHeaderRows(headerConfigJson);
        if (headerRows.isEmpty()) {
            return 0;
        }

        int rowIdx = startRow;
        for (HeaderRowConfig rowConfig : headerRows) {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(24);
            createCell(row, SUMMARY_HEADER_LABEL_START_COLUMN, rowConfig.label(), styles.headerLabel);
            mergeSummaryLabelColumns(sheet, row);

            for (int glIndex = 0; glIndex < gls.size(); glIndex++) {
                GlMaintenance gl = gls.get(glIndex);
                Object value = resolveHeaderValue(rowConfig, gl, reconDate);
                createCell(row, SUMMARY_DATA_START_COLUMN + glIndex, Objects.toString(value, ""), styles.headerValue);
            }
        }

        return headerRows.size();
    }

    private Object resolveHeaderValue(HeaderRowConfig config, GlMaintenance gl, Date reconDate) {
        String type = config.type() == null ? "" : config.type().trim().toLowerCase(Locale.ROOT);
        Object value = switch (type) {
            case "text" -> config.value() == null ? "" : config.value();
            case "field" -> resolveHeaderField(config.field(), gl, reconDate);
            case "calculation" -> evaluateHeaderCalculation(config.value(), gl, reconDate);
            case "template" -> renderTemplate(
                    config.template(),
                    field -> Objects.toString(resolveHeaderField(field, gl, reconDate), "")
            );
            default -> "";
        };

        if (value instanceof Number numberValue) {
            return BigDecimal.valueOf(numberValue.doubleValue()).toPlainString();
        }

        return value;
    }

    private double evaluateHeaderCalculation(String expression, GlMaintenance gl, Date reconDate) {
        if (expression == null || expression.isBlank()) {
            return 0.0;
        }

        String[] tokens = expression.trim().split("\\s+");
        Double running = null;
        String operator = null;

        for (String token : tokens) {
            String trimmed = token == null ? "" : token.trim();
            if (trimmed.isBlank()) {
                continue;
            }

            if ("+".equals(trimmed) || "-".equals(trimmed) || "*".equals(trimmed) || "/".equals(trimmed)) {
                operator = trimmed;
                continue;
            }

            Double value = resolveHeaderCalculationToken(trimmed, gl, reconDate);
            if (value == null) {
                continue;
            }

            if (running == null) {
                running = value;
                continue;
            }

            if (operator == null) {
                continue;
            }

            running = switch (operator) {
                case "+" -> running + value;
                case "-" -> running - value;
                case "*" -> running * value;
                case "/" -> value == 0.0 ? running : running / value;
                default -> running;
            };
            operator = null;
        }

        return running == null ? 0.0 : running;
    }

    private Double resolveHeaderCalculationToken(String token, GlMaintenance gl, Date reconDate) {
        if (token.startsWith("balance_")) {
            return resolveValue(token, gl, reconDate, null, null);
        }

        try {
            return Double.parseDouble(token);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private Object resolveHeaderField(String field, GlMaintenance gl, Date reconDate) {
        String key = field == null ? "" : field.trim();
        if (key.startsWith("balance_")) {
            return resolveValue(key, gl, reconDate, null, null);
        }
        return switch (key) {
            case "reconDate" -> safeFormatDate(reconDate);
            case "glNumber" -> gl != null ? gl.getGlNumber() : "";
            case "glName" -> gl != null ? gl.getGlName() : "";
            case "moduleName" -> gl != null && gl.getModuleType() != null ? gl.getModuleType().getModuleName() : "";
            case "statementAccount" -> gl != null ? gl.getStatementAccountNumber() : "";
            case "transactionCurrency", "currency" ->
                    (gl != null && gl.getCurrencies() != null && !gl.getCurrencies().isEmpty()) 
                            ? gl.getCurrencies().get(0).getCurrencyName() 
                            : "";
            default -> "";
        };
    }

    private List<HeaderRowConfig> parseHeaderRows(String headerConfigJson) {
        if (headerConfigJson == null || headerConfigJson.isBlank()) {
            return List.of();
        }
        try {
            List<?> rawRows = objectMapper.readValue(headerConfigJson, List.class);
            List<HeaderRowConfig> rows = new ArrayList<>();
            for (Object rowObj : rawRows) {
                if (!(rowObj instanceof Map<?, ?> rawRow)) {
                    continue;
                }
                String label = Objects.toString(rawRow.get("label"), "").trim();
                String type = Objects.toString(rawRow.get("type"), "").trim();
                String value = Objects.toString(rawRow.get("value"), "").trim();
                String field = Objects.toString(rawRow.get("field"), "").trim();
                String template = Objects.toString(rawRow.get("template"), "").trim();
                if (label.isBlank() || type.isBlank()) {
                    continue;
                }
                rows.add(new HeaderRowConfig(label, type, value, field, template));
            }
            return rows;
        } catch (Exception e) {
            log.warn("Failed to parse header config JSON", e);
            return List.of();
        }
    }

    protected List<StatusDisplayColumn> prependGlColumns(List<StatusDisplayColumn> columns) {
        if (columns != null && !columns.isEmpty()) {
            return columns;
        }
        List<StatusDisplayColumn> combined = new ArrayList<>();
        combined.add(new StatusDisplayColumn("glNumber", "GL Number", "field", ""));
        combined.add(new StatusDisplayColumn("glName", "GL Name", "field", ""));
        combined.addAll(DEFAULT_STATUS_COLUMNS);
        return combined;
    }

    private int renderComputationTree(Sheet sheet, int rowIdx, Map<String, Object> tree, GlMaintenance gl, Date reconDate, SummaryExcelStyles styles, String customBalances, Long sessionId, List<ConfiguredStatusSection> configuredStatusSections) {
        Double running = null;
        String pendingOperator = null;
        String formulaExpression = null;

        for (Map.Entry<String, Object> entry : tree.entrySet()) {
            if (!(entry.getValue() instanceof String value)) {
                continue;
            }

            String key = entry.getKey();

            if (isOperatorKey(key)) {
                pendingOperator = value;
                continue;
            }

            if (isValueKey(key)) {
                double resolvedValue = resolveValue(value, gl, reconDate, customBalances, sessionId, configuredStatusSections);
                String cellReference = amountCellReference(rowIdx + 1);

                if (running == null) {
                    running = resolvedValue;
                    formulaExpression = cellReference;
                } else if ("minus".equalsIgnoreCase(pendingOperator)) {
                    running -= resolvedValue;
                    formulaExpression = appendToFormula(formulaExpression, "-", cellReference);
                } else if ("plus".equalsIgnoreCase(pendingOperator)) {
                    running += resolvedValue;
                    formulaExpression = appendToFormula(formulaExpression, "+", cellReference);
                }

                rowIdx = createSummaryLine(sheet, rowIdx, resolveLabel(value, gl, reconDate, sessionId), resolvedValue, styles.headerLabel, styles.summaryAmount);
                continue;
            }

            if (isComputedValueKey(key) && running != null && formulaExpression != null) {
                rowIdx = createFormulaSummaryLine(sheet, rowIdx, value, formulaExpression, running, styles.headerLabel, styles.summaryVariance);
            }
        }

        return rowIdx;
    }

    private boolean isNestedCalculationTree(Map<String, Object> tree) {
        return tree != null && tree.get("calculations") instanceof List<?>;
    }

    @SuppressWarnings("unchecked")
    private int renderCalculationSteps(
            Sheet sheet,
            int rowIdx,
            Map<String, Object> tree,
            GlMaintenance gl,
            Date reconDate,
            SummaryExcelStyles styles,
            String customBalances,
            Long sessionId,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        Map<String, String> computedReferences = new LinkedHashMap<>();
        Map<String, Double> computedValues = new HashMap<>();
        List<?> calculations = (List<?>) tree.getOrDefault("calculations", Collections.emptyList());

        for (Object calculationObj : calculations) {
            if (!(calculationObj instanceof Map<?, ?> rawCalculation)) {
                continue;
            }

            Map<String, Object> calculation = (Map<String, Object>) rawCalculation;
            Object expressionObj = calculation.get("expression");
            if (!(expressionObj instanceof Map<?, ?> rawExpression)) {
                continue;
            }

            RenderedExpression renderedExpression = renderExpressionGroup(
                    sheet,
                    rowIdx,
                    (Map<String, Object>) rawExpression,
                    gl,
                    reconDate,
                    styles,
                    customBalances,
                    sessionId,
                    computedReferences,
                    computedValues,
                    configuredStatusSections
            );

            rowIdx = renderedExpression.nextRow();

            String computedName = Objects.toString(calculation.get("computed_name"), "").trim();
            if (computedName.isBlank() || renderedExpression.formula() == null || renderedExpression.formula().isBlank()) {
                continue;
            }

            int formulaRow = rowIdx;
            rowIdx = createFormulaSummaryLine(sheet, rowIdx, computedName, renderedExpression.formula(), renderedExpression.value(), styles.headerLabel, styles.summaryVariance);

            computedReferences.put(computedName, amountCellReference(formulaRow + 1));
            computedValues.put(computedName, renderedExpression.value());
        }

        return rowIdx;
    }

    @SuppressWarnings("unchecked")
    private RenderedExpression renderExpressionGroup(
            Sheet sheet,
            int rowIdx,
            Map<String, Object> group,
            GlMaintenance gl,
            Date reconDate,
            SummaryExcelStyles styles,
            String customBalances,
            Long sessionId,
            Map<String, String> computedReferences,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        List<?> items = group.get("items") instanceof List<?> list ? list : Collections.emptyList();
        String formula = null;
        Double value = null;
        String pendingOperator = null;
        int currentRow = rowIdx;

        for (Object itemObj : items) {
            if (!(itemObj instanceof Map<?, ?> rawItem)) {
                continue;
            }

            Map<String, Object> item = (Map<String, Object>) rawItem;
            String type = Objects.toString(item.get("type"), "");

            if ("operator".equalsIgnoreCase(type)) {
                pendingOperator = toExcelOperator(Objects.toString(item.get("operator"), ""));
                continue;
            }

            RenderedExpression renderedChild;
            if ("group".equalsIgnoreCase(type)) {
                renderedChild = renderExpressionGroup(
                        sheet,
                        currentRow,
                        item,
                        gl,
                        reconDate,
                        styles,
                        customBalances,
                        sessionId,
                        computedReferences,
                        computedValues,
                        configuredStatusSections
                );
            } else if ("source".equalsIgnoreCase(type)) {
                renderedChild = renderSourceNode(
                        sheet,
                        currentRow,
                        Objects.toString(item.get("source"), ""),
                        gl,
                        reconDate,
                        styles,
                        customBalances,
                        sessionId,
                        computedReferences,
                        computedValues,
                        configuredStatusSections
                );
            } else {
                continue;
            }

            currentRow = renderedChild.nextRow();

            if (formula == null) {
                formula = renderedChild.formula();
                value = renderedChild.value();
                continue;
            }

            if (pendingOperator == null || renderedChild.formula() == null) {
                continue;
            }

            formula = "(" + formula + ")" + pendingOperator + "(" + renderedChild.formula() + ")";
            value = applyOperator(value == null ? 0.0 : value, renderedChild.value(), pendingOperator);
        }

        return new RenderedExpression(currentRow, formula, value == null ? 0.0 : value);
    }

    private RenderedExpression renderSourceNode(
            Sheet sheet,
            int rowIdx,
            String source,
            GlMaintenance gl,
            Date reconDate,
            SummaryExcelStyles styles,
            String customBalances,
            Long sessionId,
            Map<String, String> computedReferences,
            Map<String, Double> computedValues,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        if (computedReferences.containsKey(source)) {
            return new RenderedExpression(
                    rowIdx,
                    computedReferences.get(source),
                    computedValues.getOrDefault(source, 0.0)
            );
        }

        double resolvedValue = resolveValue(source, gl, reconDate, customBalances, sessionId, configuredStatusSections);
        int nextRow = createSummaryLine(sheet, rowIdx, resolveLabel(source, gl, reconDate, sessionId), resolvedValue, styles.headerLabel, styles.summaryAmount);
        return new RenderedExpression(nextRow, amountCellReference(rowIdx + 1), resolvedValue);
    }

    private boolean isValueKey(String key) {
        return key != null && key.startsWith("value_");
    }

    private boolean isOperatorKey(String key) {
        return key != null && key.startsWith("operator_");
    }

    private boolean isComputedValueKey(String key) {
        return key != null && key.startsWith("computed_value_name_");
    }
    private String resolveLabel(String key, GlMaintenance gl, Date reconDate, Long sessionId) {

        if (key == null) return "";

        String normalizedKey = extractBaseSourceKey(key);

        if (!normalizedKey.startsWith("balance_") && !normalizedKey.startsWith("status_")) {
            return key;
        }

        String label;

        if (normalizedKey.startsWith("balance_")) {
            label = normalizedKey.substring("balance_".length());
        } else {
            label = normalizedKey.substring("status_".length());
        }

        if (label.contains("_plus")) {
            String firstPart = label.substring(0, label.indexOf("_plus"));
            String lastPart = label.substring(label.lastIndexOf("_") + 1);
            label = firstPart + "_" + lastPart;
        }

        label = label.replace("_", " ");
        label = capitalize(label);

        if (normalizedKey.startsWith("balance_")) {
            SourceType sourceType = extractSourceType(normalizedKey);
            BalanceSourceSelection selection = parseBalanceSourceSelection(key);
            if (sourceType == SourceType.OTHER) {
                label = rewriteCustomBalanceLabel(label);
            } else {
                label = rewriteBalanceLabelWithFileType(label, gl, reconDate, sourceType, sessionId, selection);
            }
        }

        if (normalizedKey.startsWith("status_")) {
            SourceType sourceType = extractSourceType(normalizedKey);
            String statusName = extractStatus(normalizedKey);
            String creditDebit = extractCreditDebit(normalizedKey);
            label = buildStatusCalculationLabel(statusName, creditDebit, sourceType, gl);
        }

        return label;
    }

    private String appendBranchSuffix(String label, BranchRenderContext branchContext) {
        if (label == null || label.isBlank() || branchContext == null) {
            return label == null ? "" : label;
        }
        return label + " - " + branchContext.displayLabel();
    }

    private String resolveLabel(String key) {
        return resolveLabel(key, null, null, null);
    }

    private String buildStatusCalculationLabel(String statusName, String creditDebit, SourceType sourceType, GlMaintenance gl) {
        String base = capitalize(statusName.replace("_", " ").trim());
        String side = resolveStatusFileTypeLabelFromConfigs(gl, sourceType);
        String prefix = (creditDebit == null || creditDebit.isBlank())
                ? ""
                : capitalize(creditDebit) + " ";
        return (prefix + base + " " + side).trim();
    }

    private String rewriteCustomBalanceLabel(String label) {
        if (label == null || label.isBlank()) {
            return "";
        }

        String cleaned = label.trim();
        if (cleaned.regionMatches(true, 0, "Custom ", 0, "Custom ".length())) {
            cleaned = cleaned.substring("Custom ".length()).trim();
        }

        return cleaned.endsWith(" Balance") ? cleaned : cleaned + " Balance";
    }

    private String rewriteBalanceLabelWithFileType(
            String label,
            GlMaintenance gl,
            Date reconDate,
            SourceType sourceType,
            Long sessionId,
            BalanceSourceSelection selection
    ) {
        if (sourceType == SourceType.OTHER) {
            return label;
        }

        String suffix = switch (sourceType) {
            case SOURCE -> " Source";
            case DESTINATION -> " Destination";
            case BRIDGE -> " Bridge";
            case SWEEPING_SUMMARY -> " Sweeping Summary";
            case REVENUE_COLLECTION -> " Revenue Collection";
            default -> "";
        };

        if (suffix.isBlank() || !label.endsWith(suffix)) {
            return label;
        }

        String baseLabel = label.substring(0, label.length() - suffix.length()).trim();
        if (selection != null && (selection.hasBranchCode() || selection.hasBranchName())) {
            String branchLabel = selection.hasBranchName() && selection.hasBranchCode()
                    ? selection.branchName() + " (" + selection.branchCode() + ")"
                    : (selection.hasBranchName() ? selection.branchName() : selection.branchCode());
            return baseLabel + " - " + branchLabel;
        }

        String fileTypeLabel = resolveBalanceFileTypeLabel(gl, reconDate, sourceType, sessionId, selection);
        String resolved = fileTypeLabel + " " + baseLabel;
        if (selection != null && selection.hasTag()) {
            resolved = resolved + " (" + selection.tag() + ")";
        }
        return resolved;
    }

    private String resolveBalanceFileTypeLabel(GlMaintenance gl, Date reconDate, SourceType sourceType, Long sessionId, BalanceSourceSelection selection) {
        String fileType = findBalance(gl, reconDate, sourceType, sessionId, selection)
                .map(GLBalance::getFileType)
                .orElse(null);

        if (fileType == null || fileType.isBlank()) {
            return fallbackBalanceLabel(sourceType);
        }

        return switch (fileType.trim().toUpperCase(Locale.ROOT)) {
            case "CORE" -> "GL";
            case "THIRDPARTY" -> "Thirdparty";
            case "FLOAT" -> "Float";
            case "BRIDGE" -> "Bridge";
            case "SETTLEMENT" -> "Settlement";
            case "CHARGES" -> "Charges";
            case "COMMISSIONS" -> "Commissions";
            case "SWEEPING_SUMMARY" -> "Sweeping Summary";
            case "REVENUE_COLLECTION" -> "Revenue Collection";
            default -> capitalize(fileType.toLowerCase(Locale.ROOT));
        };
    }

    private String fallbackBalanceLabel(SourceType sourceType) {
        return switch (sourceType) {
            case SOURCE -> "GL";
            case DESTINATION -> "Thirdparty";
            case BRIDGE -> "Bridge";
            case SWEEPING_SUMMARY -> "Sweeping Summary";
            case REVENUE_COLLECTION -> "Revenue Collection";
            default -> "";
        };
    }

    private String capitalize(String text) {
        String[] parts = text.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            sb.append(Character.toUpperCase(p.charAt(0)))
                    .append(p.substring(1))
                    .append(" ");
        }
        return sb.toString().trim();
    }

    // Direct total for credit-amortization-enabled GLs — reads straight off
    // CreditAmortizationTracker instead of resolving/summing live Transactions rows, since the
    // tracker already holds the exact per-day amount for the requested status. Returns null
    // (caller falls back to the Transactions-based path) when the tracker doesn't apply: a
    // non-amortization GL, a branch-split render (the tracker has no branch column), or an
    // unresolvable status.
    private Double resolveCreditAmortizationTrackerAmount(
            boolean creditAmortizationEnabled,
            BranchRenderContext branchContext,
            GlMaintenance gl,
            SourceType sourceType,
            Date reconDate,
            String status,
            boolean includePending,
            String creditDebit
    ) {
        if (!creditAmortizationEnabled || branchContext != null || status == null || status.isBlank() || reconDate == null) {
            return null;
        }
        List<String> statuses = includePending
                ? List.of(status.toLowerCase(Locale.ROOT), CONSTANTS.PENDING.toLowerCase(Locale.ROOT))
                : List.of(status.toLowerCase(Locale.ROOT));

        BigDecimal sum;
        if (creditDebit != null && !creditDebit.isBlank()) {
            String tranType = "credit".equalsIgnoreCase(creditDebit) ? "C" : "D";
            sum = creditAmortizationTrackerRepository.sumTranAmountByGlAndSourceAndTranTypeAndReconDateWindowAndStatuses(
                    gl, sourceType, tranType, reconDate, statuses);
        } else {
            sum = creditAmortizationTrackerRepository.sumSignedTranAmountByGlAndSourceAndReconDateWindowAndStatuses(
                    gl, sourceType, reconDate, statuses);
        }
        return sum != null ? sum.doubleValue() : 0.0;
    }

    private double resolveValue(
            String key,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId
    ) {
        return resolveValue(key, gl, reconDate, customBalances, sessionId, null);
    }

    private double resolveValue(
            String key,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            List<ConfiguredStatusSection> configuredStatusSections
    ) {
        return resolveValue(key, gl, reconDate, customBalances, sessionId, configuredStatusSections, null);
    }

    private double resolveValue(
            String key,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId,
            List<ConfiguredStatusSection> configuredStatusSections,
            BranchRenderContext branchContext
    ) {
        if (key == null) return 0.0;
        boolean creditAmortizationEnabled = gl != null && gl.getModuleType() != null && Boolean.TRUE.equals(gl.getModuleType().getCreditAmortizationEnabled());
        String normalizedKey = extractBaseSourceKey(key);
        BalanceSourceSelection selection = applyBranchSelection(parseBalanceSourceSelection(key), branchContext);
        Double numericLiteral = parseNumericLiteral(normalizedKey);
        if (numericLiteral != null) {
            return numericLiteral;
        }

        if (normalizedKey.startsWith("balance_")) {

            SourceType sourceType = extractSourceType(normalizedKey);

            if (sourceType == SourceType.OTHER && customBalances != null) {
                try {
                    ObjectMapper mapper = new ObjectMapper();
                    JsonNode root = mapper.readTree(customBalances);

                    JsonNode matchingNode = root.get(normalizedKey);

                    if (matchingNode != null) {

                        String from = matchingNode.path("from").asText();

                        log.info("Custom balance found for key {} -> {}", normalizedKey, matchingNode.toPrettyString());

                        if ("CALCULATION".equalsIgnoreCase(from)) {

                            String calculation = matchingNode.path("calculation").asText();

                            return evaluateCalculationTree(
                                    calculation,
                                    gl,
                                    reconDate,
                                    customBalances,
                                    sessionId
                            );
                        }

                    } else {
                        log.warn("No custom balance found for key {}", normalizedKey);
                    }

                } catch (Exception e) {
                    log.error("Failed to parse custom balances JSON", e);
                }
            }

            boolean openingRequested = normalizedKey.contains("opening_balance")
                    || normalizedKey.contains("opening_bal");

            return findBalance(gl, reconDate, sourceType, sessionId, selection)
                    .map(balance -> openingRequested
                            ? (balance.getOpeningBalance() != null ? balance.getOpeningBalance() : 0.0)
                            : (balance.getClosingBalance() != null ? balance.getClosingBalance() : 0.0))
                    .orElse(0.0);
        }

        if (normalizedKey.startsWith("status_")) {

            log.info("Key for status {}", key);
            ConfiguredStatusSection configuredSection = findConfiguredStatusByWorksheetKey(normalizedKey, configuredStatusSections);
            boolean useOriginalAmount = configuredSection != null && configuredSection.useOriginalAmount();
            if (configuredSection != null && "charge".equalsIgnoreCase(configuredSection.statusName())) {
                List<Transactions> chargeRecords = filterTransactionsByBranch(
                        findChargeBasisRecords(configuredSection, gl, reconDate), branchContext);
                return sumTransactionsByCreditDebit(chargeRecords, configuredSection.creditDebit(), false, useOriginalAmount, reconDate);
            }

            if (configuredSection != null && "no_movement".equalsIgnoreCase(configuredSection.statusName())) {
                List<Transactions> noMovementRecords = filterTransactionsByBranch(
                        findNoMovementDebits(gl, configuredSection.sourceType(), sessionId), branchContext);
                return sumTransactionsByCreditDebit(noMovementRecords, configuredSection.creditDebit(), false, useOriginalAmount, reconDate);
            }

            SourceType sourceType = extractSourceType(normalizedKey);
            String extractStatus = extractStatus(normalizedKey);
            String creditDebit = extractCreditDebit(normalizedKey);
            if (extractStatus.contains("_plus_")) {

                // status becomes the first part before _plus_
                String status = extractStatus.split("_plus_")[0];

                double baseAmount;
                double chargesTotal = 0.0;

                boolean includePending = extractStatus.contains("pending");

                List<Transactions> baseTransactions = filterTransactionsByBranch(
                        findTransactionsByStatus(status, gl, reconDate, sourceType, sessionId, includePending, creditDebit),
                        branchContext
                );

                Double trackerBaseAmount = resolveCreditAmortizationTrackerAmount(
                        creditAmortizationEnabled, branchContext, gl, sourceType, reconDate, status, includePending, creditDebit);
                baseAmount = trackerBaseAmount != null
                        ? trackerBaseAmount
                        : sumTransactionsByCreditDebit(baseTransactions, creditDebit, includePending, useOriginalAmount, reconDate);

                if (extractStatus.contains("charge")) {
                    if (configuredSection != null && configuredSection.usesInlineCharges()) {
                        chargesTotal = deduplicateTransactions(baseTransactions).stream()
                                .map(tx -> toDoubleOrZero(rawStatusFieldValue(configuredSection.inlineChargeField(), tx, false, reconDate)))
                                .reduce(0.0, Double::sum);
                    } else {
                        List<Transactions> charges = findRelatedChargesByTransactions(
                                gl,
                                sourceType,
                                reconDate,
                                baseTransactions,
                                includePending,
                                sessionId
                        );

                        if (creditDebit != null) {
                            charges = filterTransactionsByCreditDebit(charges, creditDebit);
                        }

                        chargesTotal = filterTransactionsByBranch(charges, branchContext).stream()
                                .map(Transactions::getTranAmount)
                                .filter(Objects::nonNull)
                                .reduce(BigDecimal.ZERO, BigDecimal::add).doubleValue();
                    }
                }

                return baseAmount + chargesTotal;
            }

            Double trackerAmount = resolveCreditAmortizationTrackerAmount(
                    creditAmortizationEnabled, branchContext, gl, sourceType, reconDate, extractStatus, false, creditDebit);
            if (trackerAmount != null) {
                return trackerAmount;
            }

            return sumTransactionsByCreditDebit(
                    filterTransactionsByBranch(findTransactionsByStatus(extractStatus, gl, reconDate, sourceType, sessionId, false, creditDebit), branchContext),
                    creditDebit,
                    false,
                    useOriginalAmount,
                    reconDate
            );
        }

        return 0.0;
    }

    private double evaluateCalculationTree(
            String calculation,
            GlMaintenance gl,
            Date reconDate,
            String customBalances,
            Long sessionId
    ) {

        log.info("Evaluating calculation tree: {}", calculation);

        String resolvedExpression = calculation;

        Pattern pattern = Pattern.compile("[a-zA-Z_]+");
        Matcher matcher = pattern.matcher(calculation);

        while (matcher.find()) {

            String placeholder = matcher.group();

            double value = resolvePlaceholder(placeholder, gl, reconDate, customBalances, sessionId);

            log.info("Resolved placeholder {} -> {}", placeholder, value);

            resolvedExpression = resolvedExpression.replace(
                    placeholder,
                    String.valueOf(value)
            );
        }

        log.info("Final expression after replacement: {}", resolvedExpression);

        return evaluateMathExpression(resolvedExpression);
    }
    private double evaluateMathExpression(String expression) {

        try {

            Expression exp = new ExpressionBuilder(expression).build();

            return normalizeSummaryValue(exp.evaluate());

        } catch (Exception e) {

            log.error("Failed to evaluate expression {}", expression, e);

            return 0.0;
        }
    }

    private double resolvePlaceholder(String placeholder, GlMaintenance gl, Date reconDate, String customBalances, Long sessionId) {
        if (placeholder.contains("previous_day")) {
            String[] parts = placeholder.split("_");
            String sourceName = parts[parts.length - 1];
            Date previousDate = Date.from(reconDate.toInstant().minus(1, ChronoUnit.DAYS));

            return findCustomBalance(gl, previousDate, sourceName, sessionId)
                    .map(GLBalance::getClosingBalance)
                    .orElse(0.0);
        }

        if ("float_source".equalsIgnoreCase(placeholder) || "float_destination".equalsIgnoreCase(placeholder)) {
            SourceType sourceType = "float_source".equalsIgnoreCase(placeholder) ? SourceType.SOURCE : SourceType.DESTINATION;

            Double sum = sumTransactionsByStatus("float", gl, reconDate, sourceType, sessionId, false, null);
            return sum != null ? sum : 0.0;
        }

        if ("closing_balance_sweeping_summary".equalsIgnoreCase(placeholder)
                || "opening_balance_sweeping_summary".equalsIgnoreCase(placeholder)
                || "closing_balance_revenue_collection".equalsIgnoreCase(placeholder)
                || "opening_balance_revenue_collection".equalsIgnoreCase(placeholder)) {
            return resolveValue("balance_" + placeholder, gl, reconDate, customBalances, sessionId, null);
        }

        return 0.0;
    }

    private SourceType extractSourceType(String key) {
        String normalizedKey = extractBaseSourceKey(key);
        if (normalizedKey.startsWith("status_charge_") || normalizedKey.equals("status_charge")) {
            return SourceType.SOURCE;
        }
        if (normalizedKey.endsWith("_source")) {
            return SourceType.SOURCE;
        }else if (normalizedKey.endsWith("_destination")) {
            return SourceType.DESTINATION;
        }else if (normalizedKey.endsWith("_sweeping_summary")) {
            return SourceType.SWEEPING_SUMMARY;
        }else if (normalizedKey.endsWith("_revenue_collection")) {
            return SourceType.REVENUE_COLLECTION;
        }else if(normalizedKey.contains("custom")){
            return SourceType.OTHER;

        }
        throw new IllegalArgumentException(
                "Invalid source type in computation key: " + key
        );
    }

    private Optional<GLBalance> findBalance(GlMaintenance gl, Date reconDate, SourceType sourceType, Long sessionId, BalanceSourceSelection selection) {
        log.info(
                "GL balance lookup start: glId={}, glNumber='{}', reconDate={}, sourceType={}, sessionId={}, selectionTag='{}', selectionType='{}', selectionBranchCode='{}', selectionBranchName='{}'",
                gl != null ? gl.getId() : null,
                gl != null ? gl.getGlNumber() : null,
                reconDate,
                sourceType,
                sessionId,
                selection != null ? selection.tag() : null,
                selection != null ? selection.type() : null,
                selection != null ? selection.branchCode() : null,
                selection != null ? selection.branchName() : null
        );

        List<GLBalance> balances = sessionId != null
                ? glBalanceRepository.findAllByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(gl.getId(), reconDate, sourceType, sessionId)
                : glBalanceRepository.findAllByGlMaintenance_IdAndReconDateAndSourceType(gl.getId(), reconDate, sourceType);

        log.info("GL balance lookup fetched {} candidate rows", balances == null ? 0 : balances.size());

        if (balances == null || balances.isEmpty()) {
            return Optional.empty();
        }

        List<GLBalance> filtered = balances;

        if (selection != null && selection.hasType()) {
            filtered = filtered.stream()
                    .filter(balance -> balance.getFileType() != null && balance.getFileType().equalsIgnoreCase(selection.type()))
                    .toList();
            log.info("GL balance lookup after fileType filter '{}': {} rows", selection.type(), filtered.size());
        }

        if (selection != null && selection.hasTag()) {
            final String normalizedTag = normalizeSelectorToken(selection.tag());
            filtered = filtered.stream()
                    .filter(balance -> normalizeSelectorToken(balance.getTag()).equals(normalizedTag)
                            || normalizeSelectorToken(balance.getTag()).contains(normalizedTag)
                            || normalizedTag.contains(normalizeSelectorToken(balance.getTag())))
                    .toList();
            log.info("GL balance lookup after tag filter '{}': {} rows", selection.tag(), filtered.size());
        }

        if (selection != null && selection.hasBranchCode()) {
            Long reconBranchId = resolveReconBranchId(gl, selection.branchCode());
            log.info("GL balance lookup resolved branchCode '{}' to reconBranchId={}", selection.branchCode(), reconBranchId);
            if (reconBranchId == null) {
                return Optional.empty();
            }
            filtered = filtered.stream()
                    .filter(balance -> balance.getBranch() != null
                            && Objects.equals(balance.getBranch().getId(), reconBranchId))
                    .toList();

            log.info("GL balance lookup after branch filter: {} rows", filtered.size());

            if (filtered.isEmpty()) {
                return Optional.empty();
            }
        }

        if (filtered.isEmpty()) {
            filtered = balances;
        }

        Optional<GLBalance> selected = filtered.stream()
                .sorted(Comparator.comparing(GLBalance::getId, Comparator.nullsLast(Long::compareTo)).reversed())
                .findFirst();

        log.info(
                "GL balance lookup selected: id={}, branchId={}, branchCode='{}', fileType='{}', tag='{}', openingBalance={}, closingBalance={}",
                selected.map(GLBalance::getId).orElse(null),
                selected.map(GLBalance::getBranch).map(ReconBranches::getId).orElse(null),
                selected.map(GLBalance::getBranch).map(ReconBranches::getBranchCode).orElse(null),
                selected.map(GLBalance::getFileType).orElse(null),
                selected.map(GLBalance::getTag).orElse(null),
                selected.map(GLBalance::getOpeningBalance).orElse(null),
                selected.map(GLBalance::getClosingBalance).orElse(null)
        );

        return selected;
    }

    private String extractBaseSourceKey(String key) {
        if (key == null) {
            return "";
        }
        int idx = key.indexOf('|');
        return idx >= 0 ? key.substring(0, idx) : key;
    }

    private BalanceSourceSelection parseBalanceSourceSelection(String key) {
        if (key == null || key.isBlank()) {
            return BalanceSourceSelection.empty();
        }

        String tag = null;
        String type = null;
        String branchCode = null;
        String branchName = null;
        String[] parts = key.split("\\|");
        for (int i = 1; i < parts.length; i++) {
            String[] pair = parts[i].split("=", 2);
            if (pair.length != 2) continue;
            String metaKey = pair[0].trim().toLowerCase(Locale.ROOT);
            String metaValue = decodeSelectorToken(pair[1]);
            if (metaValue == null || metaValue.isBlank()) continue;

            if ("tag".equals(metaKey)) tag = metaValue;
            if ("type".equals(metaKey)) type = metaValue;
            if ("branchcode".equals(metaKey)) branchCode = metaValue;
            if ("branchname".equals(metaKey)) branchName = metaValue;
        }

        return new BalanceSourceSelection(tag, type, branchCode, branchName);
    }

    private BalanceSourceSelection applyBranchSelection(BalanceSourceSelection selection, BranchRenderContext branchContext) {
        BalanceSourceSelection baseSelection = selection == null ? BalanceSourceSelection.empty() : selection;
        BranchRenderContext effectiveBranchContext = resolveEffectiveBranchContext(branchContext);
        if (effectiveBranchContext == null) {
            return baseSelection;
        }

        return new BalanceSourceSelection(
                baseSelection.tag(),
                baseSelection.type(),
                effectiveBranchContext.branchCode(),
                effectiveBranchContext.branchName()
        );
    }

    private Optional<ReconBranches> findReconBranchByCode(Long moduleTypeId, String branchCode) {
        if (moduleTypeId == null || branchCode == null || branchCode.isBlank()) {
            return Optional.empty();
        }
        String normalizedBranchCode = normalizeSelectorToken(branchCode);
        return reconBranchesRepository.findByModuleTypeIdWithGls(moduleTypeId).stream()
                .filter(branch -> normalizeSelectorToken(branch.getBranchCode()).equals(normalizedBranchCode))
                .findFirst();
    }

    private Long resolveReconBranchId(GlMaintenance gl, String branchCode) {
        if (gl == null || gl.getModuleType() == null) {
            return null;
        }
        return findReconBranchByCode(gl.getModuleType().getId(), branchCode)
                .map(ReconBranches::getId)
                .orElse(null);
    }

    private String decodeSelectorToken(String value) {
        try {
            return java.net.URLDecoder.decode(value, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return value;
        }
    }

    private String normalizeSelectorToken(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private List<Transactions> filterTransactionsByBranch(List<Transactions> txs, BranchRenderContext branchContext) {
        BranchRenderContext effectiveBranchContext = resolveEffectiveBranchContext(branchContext);
        if (txs == null || txs.isEmpty() || effectiveBranchContext == null) {
            return txs;
        }

        final String normalizedBranchCode = normalizeSelectorToken(effectiveBranchContext.branchCode());
        log.info("BRANCH CODE {}", normalizedBranchCode);
        if (normalizedBranchCode.isBlank()) {
            return txs;
        }

        return txs.stream()
                .filter(tx -> normalizedBranchCode.equals(normalizeSelectorToken(tx.getBranch())))
                .toList();
    }

    private record BalanceSourceSelection(String tag, String type, String branchCode, String branchName) {
        static BalanceSourceSelection empty() {
            return new BalanceSourceSelection(null, null, null, null);
        }

        boolean hasTag() {
            return tag != null && !tag.isBlank();
        }

        boolean hasType() {
            return type != null && !type.isBlank();
        }

        boolean hasBranchCode() {
            return branchCode != null && !branchCode.isBlank();
        }

        boolean hasBranchName() {
            return branchName != null && !branchName.isBlank();
        }
    }

    private Optional<GLBalance> findCustomBalance(GlMaintenance gl, Date reconDate, String sourceName, Long sessionId) {
        return sessionId != null
                ? glBalanceRepository.findByGlAccountAndReconDateAndCustomSourceIgnoreCaseAndSessionId(
                        gl.getGlNumber(),
                        reconDate,
                        sourceName,
                        sessionId
                )
                : glBalanceRepository.findByGlAccountAndReconDateAndCustomSourceIgnoreCase(
                        gl.getGlNumber(),
                        reconDate,
                        sourceName
                );
    }

    private Double sumTransactionsByStatus(
            String status,
            GlMaintenance gl,
            Date reconDate,
            SourceType sourceType,
            Long sessionId,
            boolean includePending,
            String creditDebit
    ) {
        if (creditDebit != null || resolveEffectiveBranchContext(null) != null) {
            List<Transactions> txs = findTransactionsByStatus(status, gl, reconDate, sourceType, sessionId, includePending, creditDebit);
            return sumTransactionsByCreditDebit(txs, creditDebit, includePending);
        }

        if (includePending) {
            return sessionId != null
                    ? transactionsRepository.sumTranAmountByOutstandingStatusAtReconDateAndSession(status, gl, reconDate, sourceType, sessionId)
                    : transactionsRepository.sumTranAmountByOutstandingStatusAtReconDate(status, gl, reconDate, sourceType);
        }

        return sessionId != null
                ? transactionsRepository.sumTranAmountByStatusAndSourceAndSession(status, gl, reconDate, sourceType, sessionId)
                : transactionsRepository.sumTranAmountByStatusAndSource(status, gl, reconDate, sourceType);
    }

    List<Transactions> findTransactionsByStatus(
            String status,
            GlMaintenance gl,
            Date reconDate,
            SourceType sourceType,
            Long sessionId,
            boolean includePending,
            String creditDebit
    ) {
        return findTransactionsByStatus(status, gl, reconDate, sourceType, sessionId, includePending, creditDebit, false);
    }

    private List<Transactions> findTransactionsByStatus(
            String status,
            GlMaintenance gl,
            Date reconDate,
            SourceType sourceType,
            Long sessionId,
            boolean includePending,
            String creditDebit,
            boolean outstandingOnly
    ) {
        StatusTransactionsCacheKey cacheKey = new StatusTransactionsCacheKey(
                status == null ? null : status.toLowerCase(Locale.ROOT),
                gl.getId(),
                reconDate,
                sourceType,
                sessionId,
                includePending,
                creditDebit == null ? "" : creditDebit.toLowerCase(Locale.ROOT),
                outstandingOnly
        );
        return statusTransactionsCache.get().computeIfAbsent(cacheKey, ignored ->
                fetchTransactionsByStatus(status, gl, reconDate, sourceType, sessionId, includePending, creditDebit, outstandingOnly));
    }

    private List<Transactions> fetchTransactionsByStatus(
            String status,
            GlMaintenance gl,
            Date reconDate,
            SourceType sourceType,
            Long sessionId,
            boolean includePending,
            String creditDebit,
            boolean outstandingOnly
    ) {

        // Credit-amortization-enabled modules: the record listing comes off
        // CreditAmortizationTracker's window (firstSeenDate..lastSeenDate) regardless of
        // includePending — a plain (non-"_plus_pending") status key needs this exactly as much
        // as a composite one, since a tracker row's window can now span many days past its own
        // reconDate (the amount-unchanged compaction), which the plain
        // findByStatusIgnoreCaseAndGlAndDateAndSource path below knows nothing about.
        if (gl != null && gl.getModuleType() != null && Boolean.TRUE.equals(gl.getModuleType().getCreditAmortizationEnabled())
                && status != null && !status.isBlank() && reconDate != null) {
            List<Transactions> txs = transactionsRepository.findByOutstandingStatusAtReconDateAndSourceCreditAmortization(status, gl, reconDate, sourceType);
            if (outstandingOnly) {
                txs = txs.stream()
                        .filter(tx -> tx.getReconDate() == null || !tx.getReconDate().equals(reconDate))
                        .toList();
            }
            return filterTransactionsByBranch(filterTransactionsByCreditDebit(txs, creditDebit), null);
        }

        if (includePending) {
            List<Transactions> txs = sessionId != null
                    ? transactionsRepository.findByOutstandingStatusAtReconDateAndSourceAndSession(status, gl, reconDate, sourceType, sessionId)
                    : transactionsRepository.findByOutstandingStatusAtReconDateAndSource(status, gl, reconDate, sourceType);
            if (outstandingOnly && reconDate != null) {
                txs = txs.stream()
                        .filter(tx -> tx.getReconDate() == null || !tx.getReconDate().equals(reconDate))
                        .toList();
            }
            return filterTransactionsByBranch(filterTransactionsByCreditDebit(txs, creditDebit), null);
        }

        List<Transactions> txs = sessionId != null
                ? transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSourceAndSession(status, gl, reconDate, sourceType, sessionId)
                : transactionsRepository.findByStatusIgnoreCaseAndGlAndDateAndSource(status, gl, reconDate, sourceType);
        return filterTransactionsByBranch(filterTransactionsByCreditDebit(txs, creditDebit), null);
    }

    private List<Transactions> filterTransactionsByCreditDebit(List<Transactions> txs, String creditDebit) {
        if (creditDebit == null || creditDebit.isBlank()) {
            return txs;
        }
        String normalized = creditDebit.toLowerCase(Locale.ROOT);
        if ("debit".equals(normalized)) {
            return txs.stream().filter(this::isDebitTransaction).toList();
        }
        if ("credit".equals(normalized)) {
            return txs.stream().filter(this::isCreditTransaction).toList();
        }
        return txs;
    }

    private Double sumTransactionsByCreditDebit(List<Transactions> txs, String creditDebit, boolean includePending) {
        return sumTransactionsByCreditDebit(txs, creditDebit, includePending, false, null);
    }

    private Double sumTransactionsByCreditDebit(List<Transactions> txs, String creditDebit, boolean includePending, boolean useOriginalAmount, Date reportReconDate) {
        if (txs == null || txs.isEmpty()) {
            return 0.0;
        }
        return txs.stream()
                .map(tx -> {
                    if (creditDebit != null && !creditDebit.isBlank()) {
                        BigDecimal amount = resolveSectionAmount(tx, useOriginalAmount, reportReconDate);
                        return amount != null ? amount.doubleValue() : 0.0;
                    }
                    if (includePending) {
                        return toSignedAmount(tx, useOriginalAmount, reportReconDate);
                    }
                    BigDecimal amount = resolveSectionAmount(tx, useOriginalAmount, reportReconDate);
                    return amount != null ? amount.doubleValue() : 0.0;
                })
                .filter(Objects::nonNull)
                .reduce(0.0, Double::sum);
    }

    protected BigDecimal resolveSectionAmount(Transactions tx, boolean useOriginalAmount, Date reportReconDate) {
        if (tx == null) {
            return null;
        }
        if (useOriginalAmount && tx.getOriginalAmount() != null) {
            BigDecimal asOfDate = computeOriginalAmountAsOf(tx, reportReconDate);
            return asOfDate != null ? asOfDate : tx.getOriginalAmount();
        }
        return tx.getTranAmount();
    }

    private boolean isDebitTransaction(Transactions tx) {
        if (tx == null) {
            return false;
        }
        String type = tx.getTranType();
        if (type == null) {
            return false;
        }
        return "D".equalsIgnoreCase(type.trim());
    }

    private boolean isCreditTransaction(Transactions tx) {
        if (tx == null) {
            return false;
        }
        String type = tx.getTranType();
        if (type == null) {
            return false;
        }
        return "C".equalsIgnoreCase(type.trim());
    }



    private int createSummaryLine(
            Sheet sheet,
            int rowIdx,
            String label,
            double value,
            CellStyle labelStyle,
            CellStyle valueStyle
    ) {

        Row row = sheet.createRow(rowIdx++);
        row.setHeightInPoints(24);

        createCell(row, SUMMARY_HEADER_LABEL_START_COLUMN, label, labelStyle);
        mergeSummaryLabelColumns(sheet, row);
        createAmount(row, SUMMARY_AMOUNT_COLUMN, value, valueStyle);

        return rowIdx;
    }

    private int createFormulaSummaryLine(
            Sheet sheet,
            int rowIdx,
            String label,
            String formula,
            double cachedValue,
            CellStyle labelStyle,
            CellStyle valueStyle
    ) {

        Row row = sheet.createRow(rowIdx++);
        row.setHeightInPoints(24);

        createCell(row, SUMMARY_HEADER_LABEL_START_COLUMN, label, labelStyle);
        mergeSummaryLabelColumns(sheet, row);

        Cell cell = row.createCell(SUMMARY_AMOUNT_COLUMN);
        cell.setCellFormula(formula);
        cell.setCellValue(normalizeSummaryValue(cachedValue));
        if (valueStyle != null) {
            cell.setCellStyle(valueStyle);
        }

        return rowIdx;
    }

    /**
     * Summary labels occupy the space before the first value column as one visual cell.
     * Keeping those cells merged allows the transaction table below to size columns A-C
     * independently (for example, a narrow Date column and wider reference columns).
     */
    private void mergeSummaryLabelColumns(Sheet sheet, Row row) {
        mergeSummaryLabelColumns(sheet, row, SUMMARY_DATA_START_COLUMN - 1);
    }

    private void mergeSummaryLabelColumns(Sheet sheet, Row row, int labelEndColumn) {
        if (sheet == null || row == null || labelEndColumn <= SUMMARY_HEADER_LABEL_START_COLUMN) {
            return;
        }
        CellRangeAddress mergedLabel = new CellRangeAddress(
                row.getRowNum(),
                row.getRowNum(),
                SUMMARY_HEADER_LABEL_START_COLUMN,
                labelEndColumn
        );
        sheet.addMergedRegion(mergedLabel);
        RegionUtil.setBorderTop(BorderStyle.THIN, mergedLabel, sheet);
        RegionUtil.setBorderRight(BorderStyle.THIN, mergedLabel, sheet);
        RegionUtil.setBorderBottom(BorderStyle.THIN, mergedLabel, sheet);
        RegionUtil.setBorderLeft(BorderStyle.THIN, mergedLabel, sheet);
    }

    private void applySummaryReportBranding(
            Workbook workbook,
            Sheet sheet,
            SummaryExcelStyles styles,
            int displayedColumnCount
    ) {
        if (workbook == null || sheet == null) {
            return;
        }

        int titleEndColumn = Math.max(5, Math.max(SUMMARY_DATA_START_COLUMN, displayedColumnCount - 1));
        Row titleRow = sheet.getRow(0);
        if (titleRow == null) {
            titleRow = sheet.createRow(0);
        }
        titleRow.setHeightInPoints(28);
        for (int column = SUMMARY_HEADER_LABEL_START_COLUMN; column <= titleEndColumn; column++) {
            Cell cell = titleRow.getCell(column);
            if (cell == null) {
                cell = titleRow.createCell(column);
            }
            cell.setCellStyle(styles.reportTitle);
        }
        titleRow.getCell(SUMMARY_HEADER_LABEL_START_COLUMN).setCellValue("RECONCILIATION STATEMENT");
        CellRangeAddress titleRegion = new CellRangeAddress(
                titleRow.getRowNum(),
                titleRow.getRowNum(),
                SUMMARY_HEADER_LABEL_START_COLUMN,
                titleEndColumn
        );
        sheet.addMergedRegion(titleRegion);
        RegionUtil.setBorderTop(BorderStyle.THIN, titleRegion, sheet);
        RegionUtil.setBorderRight(BorderStyle.THIN, titleRegion, sheet);
        RegionUtil.setBorderBottom(BorderStyle.THIN, titleRegion, sheet);
        RegionUtil.setBorderLeft(BorderStyle.THIN, titleRegion, sheet);

        try (InputStream logoStream = SummaryService.class.getResourceAsStream("/reports/family_bank_logo.png")) {
            if (logoStream == null) {
                log.warn("Summary report logo was not found at /reports/logo.png");
                return;
            }
            int pictureIndex = workbook.addPicture(logoStream.readAllBytes(), Workbook.PICTURE_TYPE_PNG);
            Drawing<?> drawing = sheet.createDrawingPatriarch();
            ClientAnchor anchor = workbook.getCreationHelper().createClientAnchor();
            anchor.setCol1(0);
            anchor.setRow1(1);
            anchor.setCol2(2);
            anchor.setRow2(5);
            anchor.setAnchorType(ClientAnchor.AnchorType.MOVE_DONT_RESIZE);
            drawing.createPicture(anchor, pictureIndex);
        } catch (Exception e) {
            log.warn("Unable to add the summary report logo", e);
        }
    }

    private String amountCellReference(int rowNumber) {
        return CellReference.convertNumToColString(SUMMARY_AMOUNT_COLUMN) + rowNumber;
    }

    private String appendToFormula(String currentFormula, String operator, String cellReference) {
        if (currentFormula == null || currentFormula.isBlank()) {
            return cellReference;
        }
        return currentFormula + operator + cellReference;
    }

    private String toExcelOperator(String operator) {
        return switch (operator == null ? "" : operator.toLowerCase()) {
            case "plus" -> "+";
            case "minus" -> "-";
            case "multiple" -> "*";
            case "divide" -> "/";
            default -> null;
        };
    }

    private double applyOperator(double left, double right, String operator) {
        double result = switch (operator) {
            case "+" -> left + right;
            case "-" -> left - right;
            case "*" -> left * right;
            case "/" -> right == 0.0 ? 0.0 : left / right;
            default -> right;
        };
        return normalizeSummaryValue(result);
    }



    private String extractStatus(String key) {
        if (key != null && (key.startsWith("status_charge_") || key.equals("status_charge"))) {
            return "charge";
        }
        String withoutPrefix = key.replace("status_", "");
        if (withoutPrefix.endsWith("_source")) {
            withoutPrefix = withoutPrefix.replace("_source", "");
        } else if (withoutPrefix.endsWith("_destination")) {
            withoutPrefix = withoutPrefix.replace("_destination", "");
        } else {
            throw new IllegalArgumentException("Invalid status key: " + key);
        }
        withoutPrefix = withoutPrefix.replace("_split_credits_debits", "");
        if (withoutPrefix.endsWith("_credit")) {
            withoutPrefix = withoutPrefix.substring(0, withoutPrefix.length() - "_credit".length());
        } else if (withoutPrefix.endsWith("_debit")) {
            withoutPrefix = withoutPrefix.substring(0, withoutPrefix.length() - "_debit".length());
        }
        return withoutPrefix;
    }

    private String extractCreditDebit(String key) {
        if (key == null) {
            return null;
        }
        String withoutPrefix = key.replace("status_", "");
        if (withoutPrefix.endsWith("_source")) {
            withoutPrefix = withoutPrefix.replace("_source", "");
        } else if (withoutPrefix.endsWith("_destination")) {
            withoutPrefix = withoutPrefix.replace("_destination", "");
        } else {
            return null;
        }
        withoutPrefix = withoutPrefix.replace("_split_credits_debits", "");
        if (withoutPrefix.endsWith("_credit")) {
            return "credit";
        }
        if (withoutPrefix.endsWith("_debit")) {
            return "debit";
        }
        return null;
    }

    private List<String> extractStatusKeys(Map<String, Object> tree) {
        if (isNestedCalculationTree(tree)) {
            LinkedHashSet<String> statusKeys = new LinkedHashSet<>();
            collectStatusKeys(tree.get("calculations"), statusKeys);
            return new ArrayList<>(statusKeys);
        }

        return tree.values().stream()
                .filter(v -> v instanceof String)
                .map(String.class::cast)
                .filter(v -> v.startsWith("status_"))
                .distinct()
                .toList();
    }

    @SuppressWarnings("unchecked")
    private void collectStatusKeys(Object node, LinkedHashSet<String> statusKeys) {
        if (node instanceof List<?> list) {
            for (Object item : list) {
                collectStatusKeys(item, statusKeys);
            }
            return;
        }

        if (!(node instanceof Map<?, ?> rawMap)) {
            return;
        }

        Map<String, Object> map = (Map<String, Object>) rawMap;
        String type = Objects.toString(map.get("type"), "");

        if ("source".equalsIgnoreCase(type)) {
            String source = Objects.toString(map.get("source"), "");
            if (source.startsWith("status_")) {
                statusKeys.add(source);
            }
        }

        collectStatusKeys(map.get("expression"), statusKeys);
        collectStatusKeys(map.get("items"), statusKeys);
    }
    private StatusDescriptor parseStatusKey(String key) {
        if (key == null || !key.startsWith("status_")) {
            throw new IllegalArgumentException("Invalid status key: " + key);
        }

        return new StatusDescriptor(extractStatus(key), extractSourceType(key), extractCreditDebit(key));
    }

    record StatusDescriptor(String status, SourceType sourceType, String creditDebit) {
        boolean includesCharges() {
            return status != null && (status.contains("_plus_charge") || status.contains("_plus_charges"));
        }

        boolean includesPending() {
            return status != null && status.contains("_plus_pending");
        }

        String baseStatus() {
            if (status == null) {
                return null;
            }
            return status
                    .replace("_plus_pending", "")
                    .replace("_plus_charges", "")
                    .replace("_plus_charge", "");
        }

        String displayStatusName() {
            if (creditDebit == null || creditDebit.isBlank()) {
                return baseStatus();
            }
            return creditDebit + " " + baseStatus();
        }
    }

    private List<ConfiguredStatusSection> parseConfiguredStatusSections(String statusesJson) {
        if (statusesJson == null || statusesJson.isBlank()) {
            return Collections.emptyList();
        }

        try {
            List<Map<String, Object>> rawStatuses = objectMapper.readValue(
                    statusesJson,
                    new TypeReference<List<Map<String, Object>>>() {}
            );

            List<ConfiguredStatusSection> sections = new ArrayList<>();
            for (Map<String, Object> rawStatus : rawStatuses) {
                String statusName = Objects.toString(rawStatus.get("statusName"), "").trim();
                if (statusName.isBlank()) {
                    continue;
                }

                SourceType sourceType = parseConfiguredSourceType(rawStatus.get("from"));
                if (sourceType == null) {
                    continue;
                }

                boolean includePending = asBoolean(rawStatus.get("includePending"));
                boolean outstandingOnly = asBoolean(rawStatus.get("outstandingOnly"));
                boolean useOriginalAmount = asBoolean(rawStatus.get("useOriginalAmount"));
                boolean includeCharges = asBoolean(rawStatus.get("includeCharges"));
                String chargeMode = Objects.toString(rawStatus.get("chargeMode"), "RELATED_TXN").trim();
                String inlineChargeField = Objects.toString(rawStatus.get("inlineChargeField"), "").trim();
                boolean splitCreditsDebits = asBoolean(rawStatus.get("splitCreditsDebits"));
                List<StatusDisplayColumn> statusDisplayColumns = rawStatus.containsKey("displayColumns")
                        ? parseStatusDisplayColumns(rawStatus.get("displayColumns"))
                        : null;
                List<StatusDisplayColumn> creditDisplayColumns = rawStatus.containsKey("creditDisplayColumns")
                        ? parseStatusDisplayColumns(rawStatus.get("creditDisplayColumns"))
                        : statusDisplayColumns;
                List<StatusDisplayColumn> debitDisplayColumns = rawStatus.containsKey("debitDisplayColumns")
                        ? parseStatusDisplayColumns(rawStatus.get("debitDisplayColumns"))
                        : statusDisplayColumns;
                String chargeBasisStatusId = Objects.toString(rawStatus.get("chargeBasisStatusId"), "").trim();
                String chargeBasisStatusName = Objects.toString(rawStatus.get("chargeBasisStatusName"), "").trim();

                if (splitCreditsDebits) {
                    sections.add(new ConfiguredStatusSection(
                            statusName,
                            sourceType,
                            includePending,
                            includeCharges,
                            chargeMode,
                            inlineChargeField,
                            true,
                            "debit",
                            debitDisplayColumns,
                            chargeBasisStatusId,
                            chargeBasisStatusName,
                            outstandingOnly,
                            useOriginalAmount
                    ));
                    sections.add(new ConfiguredStatusSection(
                            statusName,
                            sourceType,
                            includePending,
                            includeCharges,
                            chargeMode,
                            inlineChargeField,
                            true,
                            "credit",
                            creditDisplayColumns,
                            chargeBasisStatusId,
                            chargeBasisStatusName,
                            outstandingOnly,
                            useOriginalAmount
                    ));
                } else {
                    sections.add(new ConfiguredStatusSection(
                            statusName,
                            sourceType,
                            includePending,
                            includeCharges,
                            chargeMode,
                            inlineChargeField,
                            false,
                            null,
                            statusDisplayColumns,
                            chargeBasisStatusId,
                            chargeBasisStatusName,
                            outstandingOnly,
                            useOriginalAmount
                    ));
                }
            }

            return sections;
        } catch (Exception e) {
            log.error("Failed to parse summary statuses JSON", e);
            return Collections.emptyList();
        }
    }

    private static final List<StatusDisplayColumn> DEFAULT_MOVEMENT_COLUMNS = List.of(
            new StatusDisplayColumn("tranDate", "Date", "field", ""),
            new StatusDisplayColumn("refNum", "Ref No", "field", ""),
            new StatusDisplayColumn("tranParticular", "Narration", "field", ""),
            new StatusDisplayColumn("tranAmount", "Amount", "field", ""),
            new StatusDisplayColumn("aging", "Aging", "field", "")
    );


    private record MovementSectionConfig(boolean enabled, String outputName, List<StatusDisplayColumn> displayColumns) {}

    private MovementSectionConfig parseMovementSectionConfig(String movementSectionJson) {
        if (movementSectionJson == null || movementSectionJson.isBlank()) {
            return new MovementSectionConfig(false, "Movement Breakdown", DEFAULT_MOVEMENT_COLUMNS);
        }
        try {
            Map<String, Object> raw = objectMapper.readValue(movementSectionJson, new TypeReference<LinkedHashMap<String, Object>>() {});
            boolean enabled = asBoolean(raw.get("enabled"));
            String outputName = Objects.toString(raw.get("outputName"), "Movement Breakdown").trim();
            List<StatusDisplayColumn> displayColumns = raw.containsKey("displayColumns")
                    ? parseStatusDisplayColumns(raw.get("displayColumns"))
                    : DEFAULT_MOVEMENT_COLUMNS;
            return new MovementSectionConfig(enabled, outputName.isBlank() ? "Movement Breakdown" : outputName, displayColumns);
        } catch (Exception e) {
            log.error("Failed to parse movement section JSON", e);
            return new MovementSectionConfig(false, "Movement Breakdown", DEFAULT_MOVEMENT_COLUMNS);
        }
    }
    private void renderMovementSheet(SXSSFWorkbook workbook, SummaryExcelStyles styles, List<GlMaintenance> gls, Date startDate, Date endDate, Long sessionId, MovementSectionConfig config) {
        if (config == null || !config.enabled() || startDate == null || endDate == null || gls == null || gls.isEmpty()) {
            return;
        }

        Sheet sheet = workbook.createSheet(sanitizeWorksheetName(config.outputName()));
        List<StatusDisplayColumn> columns = config.displayColumns();
        applyMovementSheetColumnWidths(sheet, columns);
        int rowIdx = 0;

        for (GlMaintenance gl : gls) {
            List<Transactions> debits = sessionId != null
                    ? transactionsRepository.findAmortizedDebitsRelevantToRangeAndSession(gl, CONSTANTS.Debit, CONSTANTS.RESOLVED, startDate, endDate, sessionId)
                    : transactionsRepository.findAmortizedDebitsRelevantToRange(gl, CONSTANTS.Debit, CONSTANTS.RESOLVED, startDate, endDate);

            if (debits.isEmpty()) {
                continue;
            }

            List<String> debitRefs = debits.stream()
                    .map(Transactions::getUniqueRef)
                    .filter(ref -> ref != null && !ref.isBlank())
                    .collect(Collectors.toList());

            List<CreditAmortizationMovement> ledgerRows = debitRefs.isEmpty()
                    ? Collections.emptyList()
                    : (sessionId != null
                        ? creditAmortizationMovementRepository.findByGlMaintenanceAndDebitRefInAndMovementDateBetweenAndSessionId(gl, debitRefs, startDate, endDate, sessionId)
                        : creditAmortizationMovementRepository.findByGlMaintenanceAndDebitRefInAndMovementDateBetween(gl, debitRefs, startDate, endDate));

            Map<String, List<CreditAmortizationMovement>> ledgerByDebitRef = ledgerRows.stream()
                    .collect(Collectors.groupingBy(CreditAmortizationMovement::getDebitRef, LinkedHashMap::new, Collectors.toList()));

            List<String> creditRefs = ledgerRows.stream()
                    .map(CreditAmortizationMovement::getCreditRef)
                    .distinct()
                    .collect(Collectors.toList());
            Map<String, Transactions> creditsByRef = creditRefs.isEmpty()
                    ? Collections.emptyMap()
                    : transactionsRepository.findByUniqueRefInAndGlMaintenance(creditRefs, gl).stream()
                            .collect(Collectors.toMap(Transactions::getUniqueRef, tx -> tx, (a, b) -> a));

            for (Transactions debit : debits) {
                List<CreditAmortizationMovement> debitLedgerRows = ledgerByDebitRef.getOrDefault(debit.getUniqueRef(), Collections.emptyList());
                List<Transactions> debitMovements = debitLedgerRows.stream()
                        .map(ledgerRow -> {
                            Transactions creditTxn = creditsByRef.get(ledgerRow.getCreditRef());
                            if (creditTxn == null) {
                                return null;
                            }
                            Transactions displayRow = new Transactions();
                            BeanUtils.copyProperties(creditTxn, displayRow);
                            displayRow.setTranAmount(ledgerRow.getAppliedAmount());
                            displayRow.setTotalAmount(ledgerRow.getAppliedAmount());
                            return displayRow;
                        })
                        .filter(Objects::nonNull)
                        .toList();

                Row columnHeaderRow = sheet.createRow(rowIdx++);
                createCell(columnHeaderRow, 0, "Type", styles.tableHeader);
                int headerCol = 1;
                for (StatusDisplayColumn column : columns) {
                    createCell(columnHeaderRow, headerCol++, column.label(), styles.tableHeader);
                }

                Row debitRow = sheet.createRow(rowIdx++);
                createCell(debitRow, 0, "Debit", null);
                int debitCol = 1;
                for (StatusDisplayColumn column : columns) {
                    if ("tranAmount".equals(column.field())) {
                        BigDecimal startingAmount = debit.getOriginalAmount() != null ? debit.getOriginalAmount() : debit.getTranAmount();
                        createAmount(debitRow, debitCol++, startingAmount != null ? startingAmount.doubleValue() : 0.0, styles.amount);
                    } else {
                        writeStatusColumnValue(debitRow, debitCol++, column, debit, styles, false, endDate);
                    }
                }

                for (Transactions movement : debitMovements) {
                    Row movementRow = sheet.createRow(rowIdx++);
                    createCell(movementRow, 0, "Movement", null);
                    int movementCol = 1;
                    for (StatusDisplayColumn column : columns) {
                        writeStatusColumnValue(movementRow, movementCol++, column, movement, styles, false, endDate);
                    }
                }

                Row differenceRow = sheet.createRow(rowIdx++);
                createCell(differenceRow, 0, "Difference", styles.headerLabel);
                int amountColIdx = 1;
                for (int i = 0; i < columns.size(); i++) {
                    if ("tranAmount".equals(columns.get(i).field())) {
                        amountColIdx = i + 1;
                        break;
                    }
                }
                double difference = debit.getTranAmount() != null ? debit.getTranAmount().doubleValue() : 0.0;
                createAmount(differenceRow, amountColIdx, difference, styles.amount);

                rowIdx++;
            }
        }
    }

    private SourceType parseConfiguredSourceType(Object value) {
        String from = Objects.toString(value, "").trim();
        if (from.isBlank()) {
            return null;
        }

        try {
            return SourceType.valueOf(from.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warn("Unknown summary status source type: {}", from);
            return null;
        }
    }

    private boolean asBoolean(Object value) {
        if (value instanceof Boolean booleanValue) {
            return booleanValue;
        }
        return Boolean.parseBoolean(Objects.toString(value, "false"));
    }

    protected List<StatusDisplayColumn> parseStatusDisplayColumns(Object columnsObj) {
        if (!(columnsObj instanceof List<?> rawColumns)) {
            return DEFAULT_STATUS_COLUMNS;
        }

        List<StatusDisplayColumn> columns = new ArrayList<>();
        for (Object columnObj : rawColumns) {
            if (!(columnObj instanceof Map<?, ?> rawColumn)) {
                continue;
            }

            String type = Objects.toString(rawColumn.get("type"), "field").trim();
            String field = Objects.toString(rawColumn.get("field"), "").trim();
            String template = Objects.toString(rawColumn.get("template"), "").trim();

            if ("template".equalsIgnoreCase(type) && template.isBlank()) {
                continue;
            }

            if (!"template".equalsIgnoreCase(type) && field.isBlank()) {
                continue;
            }

            String label = Objects.toString(rawColumn.get("label"), "").trim();
            columns.add(new StatusDisplayColumn(
                    "template".equalsIgnoreCase(type) ? "" : field,
                    label.isBlank() ? resolveStatusColumnHeader(field) : label,
                    type,
                    template
            ));
        }

        return columns.isEmpty() ? DEFAULT_STATUS_COLUMNS : columns;
    }


    private int renderCombinedConfiguredStatusSection(
            Sheet sheet,
            int rowIdx,
            ConfiguredStatusSection section,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId,
            long[] totalRenderedRecords
    ) {
        List<StatusDisplayColumn> resolvedDisplayColumns = resolveConfiguredSectionDisplayColumns(section, displayColumns);
        String title = buildConfiguredStatusTitle(section, gls, reconDate, sessionId);
        List<Transactions> combinedTransactions = new ArrayList<>();
        List<Transactions> combinedCharges = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            List<Transactions> txs = findStatusTransactions(section, gl, reconDate, sessionId);
            combinedTransactions.addAll(txs);
            if (section.includeCharges()) {
                if (section.usesInlineCharges()) {
                    accumulateInlineChargeTotals(chargeTotalsByReconDate, txs, section.inlineChargeField());
                } else {
                    List<Transactions> charges = findRelatedChargesByTransactions(gl, section.sourceType(), reconDate, txs, section.includePending(), sessionId);
                    if (section.creditDebit() != null) {
                        charges = filterTransactionsByCreditDebit(charges, section.creditDebit());
                    }
                    combinedCharges.addAll(charges);
                }
            }
        }

        boolean useSignedAmounts = section.creditDebit() == null || section.creditDebit().isBlank();
        accumulateChargeTotals(chargeTotalsByReconDate, combinedCharges, useSignedAmounts);
        totalRenderedRecords[0] += combinedTransactions.size();
        return writeStatusSection(sheet, rowIdx, title, combinedTransactions, resolvedDisplayColumns, styles, useSignedAmounts, reconDate);
    }

    private void accumulateInlineChargeTotals(
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<Transactions> transactions,
            String inlineChargeField
    ) {
        if (transactions == null || transactions.isEmpty()) {
            return;
        }
        if (inlineChargeField == null || inlineChargeField.isBlank()) {
            return;
        }

        for (Transactions tx : deduplicateTransactions(transactions)) {
            Date chargeReconDate = tx.getReconDate() != null ? tx.getReconDate() : tx.getTranDate();
            if (chargeReconDate == null) {
                continue;
            }
            double amount = toDoubleOrZero(rawStatusFieldValue(inlineChargeField, tx, false, chargeReconDate));
            chargeTotalsByReconDate.merge(new ChargeSummaryKey(chargeReconDate, resolveChargeSource(tx)), amount, Double::sum);
        }
    }

    private double toDoubleOrZero(Object value) {
        if (value == null) return 0.0;
        if (value instanceof Number numberValue) return numberValue.doubleValue();
        String text = Objects.toString(value, "").trim();
        if (text.isBlank()) return 0.0;
        try {
            return Double.parseDouble(text.replace(",", ""));
        } catch (Exception ignore) {
            return 0.0;
        }
    }

    private String buildConfiguredStatusTitle(
            ConfiguredStatusSection section,
            List<GlMaintenance> gls,
            Date reconDate,
            Long sessionId
    ) {
        return buildCombinedStatusTitle(section.displayStatusName(), section.sourceType(), gls, reconDate, sessionId, section.creditDebit());
    }

    private List<StatusDisplayColumn> resolveConfiguredSectionDisplayColumns(
            ConfiguredStatusSection section,
            List<StatusDisplayColumn> fallbackColumns
    ) {
        if (section != null && section.displayColumns() != null && !section.displayColumns().isEmpty()) {
            return section.displayColumns();
        }
        return fallbackColumns == null || fallbackColumns.isEmpty() ? DEFAULT_STATUS_COLUMNS : fallbackColumns;
    }


    private List<Transactions> findStatusTransactions(
            ConfiguredStatusSection section,
            GlMaintenance gl,
            Date reconDate,
            Long sessionId
    ) {
        if ("charge".equalsIgnoreCase(section.statusName())) {
            return findChargeBasisRecords(section, gl, reconDate);
        }
        if ("no-movement".equalsIgnoreCase(section.statusName())) {
            return findNoMovementDebits(gl, section.sourceType(), sessionId);
        }
        return findTransactionsByStatus(section.statusName(), gl, reconDate, section.sourceType(), sessionId, section.includePending(), section.creditDebit(), section.outstandingOnly());
    }

    /** "No Movement" pseudo-status: still-outstanding debits with zero credits ever applied
     * (see TransactionsRepository.findDebitsWithNoMovement for the exact definition). A
     * current-state check, not scoped to reconDate — a debit either has a movement or it
     * doesn't, regardless of which day's report is being generated. */
    private List<Transactions> findNoMovementDebits(GlMaintenance gl, SourceType sourceType, Long sessionId) {
        return sessionId != null
                ? transactionsRepository.findDebitsWithNoMovementAndSession(gl, sourceType, CONSTANTS.Debit, CONSTANTS.RESOLVED, CONSTANTS.MOVEMENT, sessionId)
                : transactionsRepository.findDebitsWithNoMovement(gl, sourceType, CONSTANTS.Debit, CONSTANTS.RESOLVED, CONSTANTS.MOVEMENT);
    }

    /**
     * Resolves the Charge status's records: one row per unique RRN found under the selected
     * Charge Basis (either the literal "Match" status, or a real configured status) for this
     * GL and recon date, with the amount replaced by the GL's tolerance — the Charge line
     * represents the GL's allowed variance, not the underlying transaction amount.
     */
    private List<Transactions> findChargeBasisRecords(ConfiguredStatusSection section, GlMaintenance gl, Date reconDate) {
        String basisStatusName = section.chargeBasisStatusName();
        if (basisStatusName == null || basisStatusName.isBlank()) {
            log.warn("Charge section for GL={} has no resolvable Charge Basis (chargeBasisStatusId='{}') — skipping",
                    gl.getGlName(), section.chargeBasisStatusId());
            return Collections.emptyList();
        }

        boolean isMatchBasis = "MATCH".equalsIgnoreCase(section.chargeBasisStatusId());
        List<Transactions> matches = isMatchBasis
                ? transactionsRepository.findByStatusIgnoreCaseAndGlAndMatchDate(basisStatusName, gl, reconDate)
                : transactionsRepository.findByStatusIgnoreCaseAndGlAndReconDate(basisStatusName, gl, reconDate);
        log.info("Charge basis lookup: gl={} basisStatus='{}' dateField={} date={} -> {} row(s) found",
                gl.getGlName(), basisStatusName, isMatchBasis ? "matchDate" : "reconDate", reconDate, matches.size());

        Map<String, Transactions> uniqueByRrn = new LinkedHashMap<>();
        for (Transactions tx : matches) {
            String rrn = tx.getRrn();
            if (rrn == null || rrn.isBlank()) {
                continue;
            }
            uniqueByRrn.putIfAbsent(rrn, tx);
        }
        log.info("Charge basis lookup: gl={} -> {} unique RRN(s) after dedup", gl.getGlName(), uniqueByRrn.size());

        BigDecimal toleranceAmount = gl.getTolerance() != null ? gl.getTolerance() : BigDecimal.ZERO;
        List<Transactions> chargeRecords = new ArrayList<>(uniqueByRrn.size());
        for (Transactions representative : uniqueByRrn.values()) {
            chargeRecords.add(cloneTransactionWithAmount(representative, toleranceAmount));
        }
        return chargeRecords;
    }

    private static final Set<String> TRANSACTIONS_NON_COPYABLE_FIELDS = Set.of("id");

    /**
     * Builds a detached copy of a fetched Transactions row with its amount overridden —
     * never mutates the fetched entity itself, since it may still be tracked by an open
     * persistence context (Spring's open-in-view) and an in-place edit risks silently
     * flushing a fabricated amount back onto real transaction data.
     */
    private Transactions cloneTransactionWithAmount(Transactions source, BigDecimal amount) {
        Transactions copy = new Transactions();
        for (Field field : Transactions.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || TRANSACTIONS_NON_COPYABLE_FIELDS.contains(field.getName())) {
                continue;
            }
            field.setAccessible(true);
            try {
                field.set(copy, field.get(source));
            } catch (IllegalAccessException e) {
                log.warn("Charge basis: failed to copy field '{}' from source transaction: {}", field.getName(), e.getMessage());
            }
        }
        copy.setId(null);
        // Charge amount is the GL's configured tolerance as-is — if it was deliberately set
        // negative, that's intentional and must be preserved. What must NOT survive is the
        // inherited tranType: toSignedAmount()/tranType-based rendering downstream would
        // otherwise flip the sign based on whichever side the representative matched record
        // happened to come from — arbitrary noise, not something tied to the tolerance value.
        copy.setTranAmount(amount);
        copy.setTotalAmount(amount);
        copy.setTranType(null);
        return copy;
    }

    /**
     * Applies a worksheet cell's optional column filter (contains / starts-with / equals a
     * user-given value) on top of a status fetch. The filter is configured per canvas cell
     * (not per underlying status/section), since the same section can be placed on multiple
     * cells that each want to narrow it differently — so this is applied by the worksheet
     * item renderers after resolving the section's transactions, not inside the cached fetch.
     */
    private List<Transactions> filterTransactionsByColumnValue(List<Transactions> txs, String field, String matchType, String filterValue) {
        if (txs == null || txs.isEmpty() || field == null || field.isBlank() || filterValue == null || filterValue.isBlank()) {
            return txs;
        }

        String normalizedMatchType = matchType == null || matchType.isBlank()
                ? "EQUALS"
                : matchType.trim().toUpperCase(Locale.ROOT);
        String needle = filterValue.trim().toLowerCase(Locale.ROOT);

        return txs.stream()
                .filter(tx -> matchesColumnFilter(rawStatusFieldValue(field, tx, true, null), normalizedMatchType, needle))
                .toList();
    }

    private boolean matchesColumnFilter(Object rawValue, String matchType, String needle) {
        String haystack = Objects.toString(rawValue, "").trim().toLowerCase(Locale.ROOT);
        return switch (matchType) {
            case "STARTS_WITH" -> haystack.startsWith(needle);
            case "CONTAINS" -> haystack.contains(needle);
            default -> haystack.equals(needle);
        };
    }

    private int writeStatusSection(
            Sheet sheet,
            int rowIdx,
            String title,
            List<Transactions> txs,
            List<StatusDisplayColumn> columns,
            SummaryExcelStyles styles,
            boolean useSignedAmounts,
            Date reportReconDate
    ) {
        return writeStatusSection(sheet, rowIdx, title, txs, columns, styles, useSignedAmounts, reportReconDate, true);
    }

    private int writeStatusSection(
            Sheet sheet,
            int rowIdx,
            String title,
            List<Transactions> txs,
            List<StatusDisplayColumn> columns,
            SummaryExcelStyles styles,
            boolean useSignedAmounts,
            Date reportReconDate,
            boolean applyDefaultRrnSort
    ) {
        if (txs == null || txs.isEmpty()) {
            return rowIdx;
        }

        List<StatusDisplayColumn> resolvedColumns = (columns == null || columns.isEmpty()) ? DEFAULT_STATUS_COLUMNS : columns;
        List<Transactions> orderedTransactions = applyDefaultRrnSort ? sortTransactionsByRrn(txs) : txs;

        Row titleRow = sheet.createRow(rowIdx++);
        for (int column = 0; column < resolvedColumns.size(); column++) {
            createCell(titleRow, column, column == 0 ? title : "", styles.sectionHeader);
        }
        sheet.addMergedRegion(new CellRangeAddress(titleRow.getRowNum(), titleRow.getRowNum(), 0, Math.max(resolvedColumns.size() - 1, 0)));

        Row header = sheet.createRow(rowIdx++);
        for (int colIdx = 0; colIdx < resolvedColumns.size(); colIdx++) {
            createCell(header, colIdx, resolvedColumns.get(colIdx).label(), styles.tableHeader);
        }
        applyStatusColumnWidths(sheet, resolvedColumns);

        log.info("Rendering {} transactions for section {}", orderedTransactions.size(), title);

        for (Transactions tx : orderedTransactions) {
            Row r = sheet.createRow(rowIdx++);
            for (int colIdx = 0; colIdx < resolvedColumns.size(); colIdx++) {
                writeStatusColumnValue(r, colIdx, resolvedColumns.get(colIdx), tx, styles, useSignedAmounts, reportReconDate);
            }
        }

        return rowIdx + 1;
    }

    private String buildStatusTitle(
            String statusName,
            SourceType sourceType,
            GlMaintenance gl,
            Date reconDate,
            Long sessionId,
            String creditDebit
    ) {
        String label = resolveStatusFileTypeLabelFromConfigs(gl, sourceType);
        return (capitalize(stripSourceSuffix(applyCreditDebitPrefix(statusName, creditDebit))) + " " + label)
                .toUpperCase(Locale.ROOT);
    }

    private String buildCombinedStatusTitle(
            String statusName,
            SourceType sourceType,
            List<GlMaintenance> gls,
            Date reconDate,
            Long sessionId,
            String creditDebit
    ) {
        String label = resolveCombinedStatusFileTypeLabelFromConfigs(gls, sourceType);
        return (capitalize(stripSourceSuffix(applyCreditDebitPrefix(statusName, creditDebit))) + " " + label)
                .toUpperCase(Locale.ROOT);
    }

    private String applyCreditDebitPrefix(String statusName, String creditDebit) {
        if (creditDebit == null || creditDebit.isBlank()) {
            return statusName;
        }
        String trimmed = statusName == null ? "" : statusName.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        String prefix = creditDebit.toLowerCase(Locale.ROOT) + " ";
        if (lower.startsWith(prefix)) {
            return trimmed;
        }
        return creditDebit + " " + trimmed;
    }

    private String stripSourceSuffix(String statusName) {
        if (statusName == null) {
            return "";
        }
        String trimmed = statusName.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith(" source")) {
            return trimmed.substring(0, trimmed.length() - " source".length()).trim();
        }
        if (lower.endsWith(" destination")) {
            return trimmed.substring(0, trimmed.length() - " destination".length()).trim();
        }
        return trimmed;
    }

    private String resolveStatusFileTypeLabelFromConfigs(GlMaintenance gl, SourceType sourceType) {
        if (sourceType == SourceType.OTHER) {
            return "Custom";
        }
        if (gl == null) {
            return capitalize(sourceType.name().toLowerCase(Locale.ROOT));
        }

        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(gl.getId(), sourceType);
        String preferred = pickPreferredFileType(configs);
        if (preferred == null || preferred.isBlank()) {
            return capitalize(sourceType.name().toLowerCase(Locale.ROOT));
        }
        return capitalize(preferred.toLowerCase(Locale.ROOT));
    }

    private String resolveCombinedStatusFileTypeLabelFromConfigs(
            List<GlMaintenance> gls,
            SourceType sourceType
    ) {
        if (sourceType == SourceType.OTHER) {
            return "Custom";
        }

        if (gls == null || gls.isEmpty()) {
            return capitalize(sourceType.name().toLowerCase(Locale.ROOT));
        }

        Set<String> labels = new LinkedHashSet<>();
        for (GlMaintenance gl : gls) {
            labels.add(resolveStatusFileTypeLabelFromConfigs(gl, sourceType));
        }

        if (labels.isEmpty()) {
            return capitalize(sourceType.name().toLowerCase(Locale.ROOT));
        }

        return labels.size() == 1 ? labels.iterator().next() : "Mixed";
    }

    private String pickPreferredFileType(List<FileConfig> configs) {
        if (configs == null || configs.isEmpty()) {
            return null;
        }
        Set<String> fileTypes = new LinkedHashSet<>();
        for (FileConfig config : configs) {
            if (config != null && config.getFileType() != null) {
                fileTypes.add(config.getFileType().name());
            }
        }
        if (fileTypes.isEmpty()) {
            return null;
        }
        List<String> nonFloat = fileTypes.stream()
                .filter(type -> !"FLOAT".equalsIgnoreCase(type))
                .sorted()
                .toList();
        if (!nonFloat.isEmpty()) {
            return nonFloat.get(0);
        }
        return "FLOAT";
    }

    private List<String> extractWorksheetStatusKeys(Map<String, Object> tree) {
        if (tree == null) {
            return Collections.emptyList();
        }

        Object sheetObj = tree.get("sheet");
        if (!(sheetObj instanceof Map<?, ?> rawSheet)) {
            return Collections.emptyList();
        }

        Object cellsObj = rawSheet.get("cells");
        if (!(cellsObj instanceof Map<?, ?> rawCells)) {
            return Collections.emptyList();
        }

        List<WorksheetSectionRef> sections = new ArrayList<>();
        for (Map.Entry<?, ?> entry : rawCells.entrySet()) {
            String address = Objects.toString(entry.getKey(), "").trim();
            if (address.isBlank()) {
                continue;
            }
            if (!(entry.getValue() instanceof Map<?, ?> rawCell)) {
                continue;
            }
            String kind = Objects.toString(rawCell.get("kind"), "");
            if (!"section".equalsIgnoreCase(kind)) {
                continue;
            }
            String source = Objects.toString(rawCell.get("source"), "").trim();
            if (!source.startsWith("status_")) {
                continue;
            }
            sections.add(new WorksheetSectionRef(address, source));
        }

        if (sections.isEmpty()) {
            return Collections.emptyList();
        }

        sections.sort(Comparator
                .comparingInt((WorksheetSectionRef ref) -> ref.row)
                .thenComparingInt(ref -> ref.col));

        return sections.stream().map(ref -> ref.source).toList();
    }

    private static class WorksheetSectionRef {
        final String address;
        final String source;
        final int row;
        final int col;

        WorksheetSectionRef(String address, String source) {
            this.address = address;
            this.source = source;
            this.row = parseWorksheetRow(address);
            this.col = parseWorksheetColumn(address);
        }
    }

    private static class WorksheetOrderedItem {
        final String address;
        final String kind;
        final String source;
        final String formula;
        final String outputName;
        final String sheetName;
        final boolean sortByTranAmount;
        final boolean splitPerBranch;
        final String branchSplitGroupId;
        final String filterField;
        final String filterMatchType;
        final String filterValue;
        final int row;
        final int col;

        WorksheetOrderedItem(String address, String kind, String source, String formula, String outputName, String sheetName) {
            this(address, kind, source, formula, outputName, sheetName, false, false, null);
        }

        WorksheetOrderedItem(String address, String kind, String source, String formula, String outputName, String sheetName, boolean sortByTranAmount) {
            this(address, kind, source, formula, outputName, sheetName, sortByTranAmount, false, null);
        }

        WorksheetOrderedItem(String address, String kind, String source, String formula, String outputName, String sheetName, boolean sortByTranAmount, boolean splitPerBranch) {
            this(address, kind, source, formula, outputName, sheetName, sortByTranAmount, splitPerBranch, null);
        }

        WorksheetOrderedItem(String address, String kind, String source, String formula, String outputName, String sheetName, boolean sortByTranAmount, boolean splitPerBranch, String branchSplitGroupId) {
            this(address, kind, source, formula, outputName, sheetName, sortByTranAmount, splitPerBranch, branchSplitGroupId, null, null, null);
        }

        WorksheetOrderedItem(String address, String kind, String source, String formula, String outputName, String sheetName, boolean sortByTranAmount, boolean splitPerBranch, String branchSplitGroupId, String filterField, String filterMatchType, String filterValue) {
            this.address = address;
            this.kind = kind;
            this.source = source;
            this.formula = formula;
            this.outputName = outputName;
            this.sheetName = sheetName;
            this.sortByTranAmount = sortByTranAmount;
            this.splitPerBranch = splitPerBranch;
            this.branchSplitGroupId = branchSplitGroupId;
            this.filterField = filterField;
            this.filterMatchType = filterMatchType;
            this.filterValue = filterValue;
            this.row = parseWorksheetRow(address);
            this.col = parseWorksheetColumn(address);
        }
    }

    private record BranchRenderContext(String branchCode, String branchName, Long reconBranchId) {
        String displayLabel() {
            if (branchName != null && !branchName.isBlank() && branchCode != null && !branchCode.isBlank()) {
                return branchName + " (" + branchCode + ")";
            }
            if (branchName != null && !branchName.isBlank()) {
                return branchName;
            }
            return branchCode == null ? "Unknown Branch" : branchCode;
        }
    }

    private static class BranchCodeComparator implements Comparator<String> {
        @Override
        public int compare(String left, String right) {
            String normalizedLeft = left == null ? "" : left.trim();
            String normalizedRight = right == null ? "" : right.trim();
            if (normalizedLeft.isBlank() && normalizedRight.isBlank()) {
                return 0;
            }
            if (normalizedLeft.isBlank()) {
                return 1;
            }
            if (normalizedRight.isBlank()) {
                return -1;
            }

            try {
                long leftNumber = Long.parseLong(normalizedLeft);
                long rightNumber = Long.parseLong(normalizedRight);
                return Long.compare(leftNumber, rightNumber);
            } catch (NumberFormatException ex) {
                return normalizedLeft.toUpperCase(Locale.ROOT).compareTo(normalizedRight.toUpperCase(Locale.ROOT));
            }
        }
    }

    private record HeaderRowConfig(
            String label,
            String type,
            String value,
            String field,
            String template
    ) {}

    private static int parseWorksheetRow(String address) {
        if (address == null) {
            return Integer.MAX_VALUE;
        }
        String digits = address.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    private static int parseWorksheetColumn(String address) {
        if (address == null) {
            return Integer.MAX_VALUE;
        }
        String letters = address.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT);
        if (letters.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        int col = 0;
        for (char c : letters.toCharArray()) {
            col = col * 26 + (c - 'A' + 1);
        }
        return col;
    }

    private int renderStatusSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            GlMaintenance gl,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId
    ) {
        log.info("Rendering section for status key: {}", statusKey);

        StatusDescriptor descriptor = parseStatusKey(statusKey);

        String title = buildStatusTitle(descriptor.displayStatusName(), descriptor.sourceType(), gl, reconDate, sessionId, descriptor.creditDebit());

        List<Transactions> txs = findTransactionsByStatus(
                descriptor.baseStatus(),
                gl,
                reconDate,
                descriptor.sourceType(),
                sessionId,
                descriptor.includesPending(),
                descriptor.creditDebit()
        );
        List<Transactions> charges = descriptor.includesCharges()
                ? findRelatedChargesByRrns(gl, descriptor.sourceType(), reconDate, txs.stream().map(Transactions::getRrn).filter(Objects::nonNull).distinct().toList(), sessionId)
                : Collections.emptyList();
        if (descriptor.creditDebit() != null) {
            charges = filterTransactionsByCreditDebit(charges, descriptor.creditDebit());
        }
        boolean useSignedAmounts = descriptor.creditDebit() == null || descriptor.creditDebit().isBlank();
        accumulateChargeTotals(chargeTotalsByReconDate, charges, useSignedAmounts);
        return writeStatusSection(sheet, rowIdx, title, txs, displayColumns, styles, useSignedAmounts, reconDate);
    }

    private int renderCombinedStatusSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId,
            long[] totalRenderedRecords
    ) {
        return renderCombinedStatusSection(
                sheet,
                rowIdx,
                statusKey,
                gls,
                reconDate,
                styles,
                chargeTotalsByReconDate,
                displayColumns,
                sessionId,
                totalRenderedRecords,
                null
        );
    }

    private int renderCombinedStatusSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId,
            long[] totalRenderedRecords,
            String titleOverride
    ) {
        return renderCombinedStatusSection(
                sheet,
                rowIdx,
                statusKey,
                gls,
                reconDate,
                styles,
                chargeTotalsByReconDate,
                displayColumns,
                sessionId,
                totalRenderedRecords,
                titleOverride,
                false,
                false
        );
    }

    private int renderCombinedStatusSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId,
            long[] totalRenderedRecords,
            String titleOverride,
            boolean sortByTranAmount,
            boolean splitPerBranch
    ) {
        return renderCombinedStatusSection(
                sheet,
                rowIdx,
                statusKey,
                gls,
                reconDate,
                styles,
                chargeTotalsByReconDate,
                displayColumns,
                sessionId,
                totalRenderedRecords,
                titleOverride,
                sortByTranAmount,
                splitPerBranch,
                null
        );
    }

    private int renderCombinedStatusSection(
            Sheet sheet,
            int rowIdx,
            String statusKey,
            List<GlMaintenance> gls,
            Date reconDate,
            SummaryExcelStyles styles,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            Long sessionId,
            long[] totalRenderedRecords,
            String titleOverride,
            boolean sortByTranAmount,
            boolean splitPerBranch,
            BranchRenderContext branchContext
    ) {
        log.info("Rendering combined section for status key: {}", statusKey);

        StatusDescriptor descriptor = parseStatusKey(statusKey);
        String title = (titleOverride != null && !titleOverride.isBlank())
                ? titleOverride
                : buildCombinedStatusTitle(descriptor.displayStatusName(), descriptor.sourceType(), gls, reconDate, sessionId, descriptor.creditDebit());
        title = appendBranchSuffix(title, branchContext);
        List<Transactions> combinedTransactions = new ArrayList<>();
        List<Transactions> combinedCharges = new ArrayList<>();

        for (GlMaintenance gl : gls) {
            List<Transactions> txs = filterTransactionsByBranch(findTransactionsByStatus(
                    descriptor.baseStatus(),
                    gl,
                    reconDate,
                    descriptor.sourceType(),
                    sessionId,
                    descriptor.includesPending(),
                    descriptor.creditDebit()
            ), branchContext);
            combinedTransactions.addAll(txs);

            if (descriptor.includesCharges()) {
                List<Transactions> charges = findRelatedChargesByRrns(
                        gl,
                        descriptor.sourceType(),
                        reconDate,
                        txs.stream().map(Transactions::getRrn).filter(Objects::nonNull).distinct().toList(),
                        sessionId
                );
                if (descriptor.creditDebit() != null) {
                    charges = filterTransactionsByCreditDebit(charges, descriptor.creditDebit());
                }
                combinedCharges.addAll(charges);
            }
        }

        boolean useSignedAmounts = descriptor.creditDebit() == null || descriptor.creditDebit().isBlank();
        accumulateChargeTotals(chargeTotalsByReconDate, combinedCharges, useSignedAmounts);
        totalRenderedRecords[0] += combinedTransactions.size();
        if (splitPerBranch && branchContext == null && isBranchModule(gls)) {
            return writeStatusSectionsSplitPerBranch(
                    sheet,
                    rowIdx,
                    title,
                    combinedTransactions,
                    displayColumns,
                    styles,
                    useSignedAmounts,
                    reconDate,
                    sortByTranAmount
            );
        }
        if (sortByTranAmount) {
            combinedTransactions = sortTransactionsByAmountDesc(combinedTransactions);
        }
        return writeStatusSection(sheet, rowIdx, title, combinedTransactions, displayColumns, styles, useSignedAmounts, reconDate, !sortByTranAmount);
    }

    private List<Transactions> sortTransactionsByAmountDesc(List<Transactions> transactions) {
        if (transactions == null || transactions.isEmpty()) {
            return transactions;
        }
        return transactions.stream()
                .sorted(Comparator.comparing(
                        (Transactions tx) -> tx.getTranAmount() == null ? BigDecimal.ZERO : tx.getTranAmount(),
                        Comparator.reverseOrder()
                ))
                .toList();
    }

    private List<Transactions> sortTransactionsByRrn(List<Transactions> transactions) {
        if (transactions == null || transactions.isEmpty()) {
            return transactions;
        }
        return transactions.stream()
                .sorted(Comparator
                        .comparing((Transactions tx) -> normalizeRrnForComparison(tx.getRrn()), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(tx -> Objects.toString(tx.getRrn(), ""), String.CASE_INSENSITIVE_ORDER)
                )
                .toList();
    }

    private boolean isBranchModule(List<GlMaintenance> gls) {
        return gls != null && gls.stream().anyMatch(gl ->
                gl != null
                        && gl.getModuleType() != null
                        && gl.getModuleType().getReconType() != null
                        && "BRANCH".equalsIgnoreCase(gl.getModuleType().getReconType().name())
        );
    }

    private int writeStatusSectionsSplitPerBranch(
            Sheet sheet,
            int rowIdx,
            String baseTitle,
            List<Transactions> txs,
            List<StatusDisplayColumn> columns,
            SummaryExcelStyles styles,
            boolean useSignedAmounts,
            Date reportReconDate,
            boolean sortByTranAmount
    ) {
        if (txs == null || txs.isEmpty()) {
            return writeStatusSection(sheet, rowIdx, baseTitle, Collections.emptyList(), columns, styles, useSignedAmounts, reportReconDate);
        }

        Map<String, List<Transactions>> groupedTransactions = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Transactions tx : txs) {
            groupedTransactions.computeIfAbsent(resolveBranchSectionLabel(tx), key -> new ArrayList<>()).add(tx);
        }

        for (Map.Entry<String, List<Transactions>> entry : groupedTransactions.entrySet()) {
            List<Transactions> branchTransactions = entry.getValue();
            if (sortByTranAmount) {
                branchTransactions = sortTransactionsByAmountDesc(branchTransactions);
            }
            rowIdx = writeStatusSection(
                    sheet,
                    rowIdx,
                    baseTitle + " - " + entry.getKey(),
                    branchTransactions,
                    columns,
                    styles,
                    useSignedAmounts,
                    reportReconDate,
                    !sortByTranAmount
            );
        }

        return rowIdx;
    }

    private String resolveBranchSectionLabel(Transactions tx) {
        if (tx == null) {
            return "Unknown Branch";
        }

        String branchName = Objects.toString(tx.getBranch(), "").trim();
        String branchCode = Objects.toString(tx.getSolId(), "").trim();
        if (!branchName.isBlank() && !branchCode.isBlank()) {
            return branchName + " (" + branchCode + ")";
        }
        if (!branchName.isBlank()) {
            return branchName;
        }
        if (!branchCode.isBlank()) {
            return branchCode;
        }
        return "Unknown Branch";
    }

    public long getAgeInDays(Date transactionReconDate, Date reportReconDate) {
        if (transactionReconDate == null || reportReconDate == null) {
            return 0L;
        }

        LocalDate transactionLocalDate = Instant.ofEpochMilli(transactionReconDate.getTime())
                .atZone(ZoneOffset.UTC)
                .toLocalDate();
        LocalDate reportLocalDate = Instant.ofEpochMilli(reportReconDate.getTime())
                .atZone(ZoneOffset.UTC)
                .toLocalDate();

        long days = ChronoUnit.DAYS.between(transactionLocalDate, reportLocalDate);

        return days >= 0 ? days : 0;
    }

    private double toSignedAmount(Transactions tx) {
        return toSignedAmount(tx, false, null);
    }

    private double toSignedAmount(Transactions tx, boolean useOriginalAmount, Date reportReconDate) {
        BigDecimal resolved = resolveSectionAmount(tx, useOriginalAmount, reportReconDate);
        double amount = resolved != null ? resolved.doubleValue() : 0.0;
        if ("D".equalsIgnoreCase(tx.getTranType())) {
            return -amount;
        }
        return amount;
    }

    // Scoped to the Balance/Pending section for credit-amortization-enabled modules: a debit's
    // live tran_amount reflects amortization up to NOW, not up to reportReconDate. Instead of
    // reconstructing (original_amount minus ledger movements), read the exact value straight off
    // CreditAmortizationTracker — one row per day that debit was touched by recon, so its
    // tran_amount for a given day is a direct lookup, not a subtraction. Every other section
    // (Resolved, charges, non-amortization modules, etc.) keeps reading the live value unchanged.
    private double resolveTranAmountColumnValue(Transactions tx, boolean useSignedAmounts, Date reportReconDate) {
        BigDecimal amount = shouldReconstructTranAmountAsOfDate(tx, reportReconDate)
                ? resolveCreditAmortizationTrackedAmount(tx, reportReconDate)
                : tx.getTranAmount();
        amount = amount != null ? amount : BigDecimal.ZERO;
        if (!useSignedAmounts) {
            return amount.doubleValue();
        }
        return "D".equalsIgnoreCase(tx.getTranType()) ? -amount.doubleValue() : amount.doubleValue();
    }

    private boolean shouldReconstructTranAmountAsOfDate(Transactions tx, Date reportReconDate) {
        if (tx == null || reportReconDate == null || tx.getTranType() == null) {
            return false;
        }
        ModuleType moduleType = tx.getModuleType();
        if (moduleType == null || !Boolean.TRUE.equals(moduleType.getCreditAmortizationEnabled())) {
            return false;
        }
        // The side being amortized down (tracked toward Resolved) is debits normally, but
        // credits for a reversed (amortizeCredits) module — see CreditService.
        String balanceSideType = Boolean.TRUE.equals(moduleType.getAmortizeCredits()) ? "C" : "D";
        if (!balanceSideType.equalsIgnoreCase(tx.getTranType())) {
            return false;
        }
        String status = tx.getStatus();
        return status != null && (status.equalsIgnoreCase(CONSTANTS.PENDING) || status.equalsIgnoreCase("Balance"));
    }

    BigDecimal resolveCreditAmortizationTrackedAmount(Transactions tx, Date asOfDate) {

        if (tx.getId() == null || asOfDate == null) {
            return BigDecimal.ZERO;
        }

        return creditAmortizationTrackerRepository
                .findByTransactionIdAndReconDateBetween(tx.getId(), asOfDate)
                .map(CreditAmortizationTracker::getTranAmount)
                .orElse(BigDecimal.ZERO);
    }

    private double sumTransactionAmounts(List<Transactions> transactions) {
        return transactions.stream()
                .mapToDouble(this::toSignedAmount)
                .sum();
    }

    public void writeStatusColumnValue(Row row, int colIdx, StatusDisplayColumn column, Transactions tx, SummaryExcelStyles styles, boolean useSignedAmounts, Date reportReconDate) {
        writeStatusColumnValue(row, colIdx, column, tx, styles.amount, useSignedAmounts, reportReconDate);
    }

    // Callers with their own style bundle (e.g. MonthlyReportService, which is intentionally
    // independent of SummaryExcelStyles) only ever need the one amount CellStyle out of this
    // — every other branch below writes unstyled.
    public void writeStatusColumnValue(Row row, int colIdx, StatusDisplayColumn column, Transactions tx, CellStyle amountStyle, boolean useSignedAmounts, Date reportReconDate) {
        Object value = extractStatusColumnValue(column, tx, useSignedAmounts, reportReconDate);

        if (isAmountStatusField(column.field()) && value instanceof Number numberValue) {
            createAmount(row, colIdx, numberValue.doubleValue(), amountStyle);
            return;
        }

        if (value instanceof Number number) {
            createCell(row, colIdx, number.longValue(), null);
            return;
        }

        if (value instanceof Date dateValue) {
            createCell(row, colIdx, safeFormatDate(dateValue), null);
            return;
        }

        if (value instanceof LocalDateTime localDateTimeValue) {
            createCell(row, colIdx, localDateTimeValue.toString(), null);
            return;
        }

        if (value instanceof LocalDate localDateValue) {
            createCell(row, colIdx, localDateValue.toString(), null);
            return;
        }

        if (value instanceof Boolean booleanValue) {
            createCell(row, colIdx, booleanValue ? "Yes" : "No", null);
            return;
        }

        createCell(row, colIdx, Objects.toString(value, ""), null);
    }

    private boolean isAmountStatusField(String field) {
        return switch (field == null ? "" : field.trim()) {
            case "tranAmount", "absoluteValue", "totalAmount", "commissionAmount", "feeAmount" -> true;
            default -> false;
        };
    }

    private Object extractStatusColumnValue(StatusDisplayColumn column, Transactions tx, boolean useSignedAmounts, Date reportReconDate) {
        if (column != null && "template".equalsIgnoreCase(column.type())) {
            return renderStatusTemplate(column.template(), tx, useSignedAmounts, reportReconDate);
        }

        return rawStatusFieldValue(column == null ? "" : column.field(), tx, useSignedAmounts, reportReconDate);
    }

    private Object rawStatusFieldValue(String field, Transactions tx, boolean useSignedAmounts, Date reportReconDate) {
        return switch (field == null ? "" : field.trim()) {
            case "glNumber" -> tx.getGlMaintenance() != null ? tx.getGlMaintenance().getGlNumber() : "";
            case "glName" -> tx.getGlMaintenance() != null ? tx.getGlMaintenance().getGlName() : "";
            case "glCurrency" -> tx.getGlMaintenance() != null && tx.getGlMaintenance().getCurrencies() != null
                    && !tx.getGlMaintenance().getCurrencies().isEmpty()
                    ? tx.getGlMaintenance().getCurrencies().get(0).getCurrencyName()
                    : "";
            case "reconDate" -> tx.getReconDate();
            case "tranDate" -> tx.getTranDate();
            case "valueDate" -> tx.getValueDate();
            case "rrn" -> tx.getRrn();
            case "refNum" -> tx.getRefNum();
            case "tranId" -> tx.getTranId();
            case "tranParticular" -> tx.getTranParticular();
            case "tranParticular2" -> tx.getTranParticular2();
            case "tranRemarks" -> tx.getTranRemarks();
            case "status" -> tx.getStatus();
            case "source" -> tx.getSource() != null ? tx.getSource().name() : "";
            case "tranType" -> tx.getTranType();
            case "tranAmount" -> resolveTranAmountColumnValue(tx, useSignedAmounts, reportReconDate);
            case "absoluteValue" -> toSignedAmount(tx);
            case "totalAmount" -> tx.getTotalAmount();
            case "commissionAmount" -> tx.getCommissionAmount();
            case "feeAmount" -> tx.getFeeAmount();
            case "exceptionReason" -> tx.getExceptionReason();
            case "uniqueRef" -> tx.getUniqueRef();
            case "correspondingRef" -> tx.getCorrespondingRef();
            case "phoneNumber" -> tx.getPhoneNumber();
            case "customerAccount" -> tx.getCustomerAccount();
            case "solId" -> tx.getSolId();
            case "sessionName" -> tx.getSession() != null ? tx.getSession().getSessionName() : "";
            case "columnA" -> tx.getColumnA();
            case "columnB" -> tx.getColumnB();
            case "columnC" -> tx.getColumnC();
            case "columnD" -> tx.getColumnD();
            case "columnE" -> tx.getColumnE();
            case "columnF" -> tx.getColumnF();
            case "columnG" -> tx.getColumnG();
            case "columnH" -> tx.getColumnH();
            case "columnI" -> tx.getColumnI();
            case "columnJ" -> tx.getColumnJ();
            case "columnK" -> tx.getColumnK();
            case "columnL" -> tx.getColumnL();
            case "columnM" -> tx.getColumnM();
            case "columnN" -> tx.getColumnN();
            case "columnO" -> tx.getColumnO();
            case "columnP" -> tx.getColumnP();
            case "columnQ" -> tx.getColumnQ();
            case "columnR" -> tx.getColumnR();
            case "columnS" -> tx.getColumnS();
            case "columnT" -> tx.getColumnT();
            case "columnU" -> tx.getColumnU();
            case "columnV" -> tx.getColumnV();
            case "columnW" -> tx.getColumnW();
            case "columnX" -> tx.getColumnX();
            case "columnY" -> tx.getColumnY();
            case "columnZ" -> tx.getColumnZ();
            case "aging" -> getAgeInDays(tx.getReconDate() != null ? tx.getReconDate() : tx.getTranDate(), reportReconDate);
            case "originalAmount" -> resolveOriginalAmountAsOfReportDate(tx, reportReconDate);
            default -> resolveTransactionFieldValue(tx, field);
        };
    }


    public BigDecimal computeOriginalAmountAsOf(Transactions tx, Date asOfDate) {
        if (tx == null || tx.getOriginalAmount() == null) {
            return null;
        }
        if (tx.getUniqueRef() == null || tx.getUniqueRef().isBlank() || asOfDate == null) {
            return tx.getOriginalAmount();
        }
        BigDecimal amortizedBeforeDate = creditAmortizationMovementRepository
                .sumAppliedAmountForDebitBefore(tx.getUniqueRef(), asOfDate);
        return tx.getOriginalAmount().subtract(amortizedBeforeDate != null ? amortizedBeforeDate : BigDecimal.ZERO);
    }

    private Object resolveOriginalAmountAsOfReportDate(Transactions tx, Date reportReconDate) {
        BigDecimal value = resolveCreditAmortizationEnabledOriginalAmount(tx, reportReconDate);
        if (value == null) {
            value = computeOriginalAmountAsOf(tx, reportReconDate);
        }
        return value != null ? value : "";
    }


    private BigDecimal resolveCreditAmortizationEnabledOriginalAmount(Transactions tx, Date reportReconDate) {
        if (tx == null || tx.getId() == null || reportReconDate == null) {
            return null;
        }
        ModuleType moduleType = tx.getModuleType();
        if (moduleType == null || !Boolean.TRUE.equals(moduleType.getCreditAmortizationEnabled())) {
            return null;
        }
        return creditAmortizationTrackerRepository
                .findByTransactionIdAndReconDateBetween(tx.getId(), reportReconDate)
                .map(CreditAmortizationTracker::getPreviousAmount)
                .orElse(null);
    }

    private Object resolveTransactionFieldValue(Transactions tx, String fieldName) {
        if (tx == null || fieldName == null || fieldName.isBlank()) {
            return "";
        }

        String normalizedFieldName = fieldName.trim();
        Field field = TRANSACTION_FIELD_LOOKUP.get(normalizedFieldName);
        if (field == null) {
            field = TRANSACTION_FIELD_LOOKUP.get(normalizedFieldName.toLowerCase(Locale.ROOT));
        }
        if (field == null) {
            return "";
        }

        try {
            Object value = field.get(tx);
            return value != null ? value : "";
        } catch (IllegalAccessException e) {
            log.debug("Unable to access transaction field '{}'", fieldName, e);
            return "";
        }
    }

    private static Map<String, Field> buildTransactionFieldLookup() {
        Map<String, Field> lookup = new HashMap<>();
        for (Field field : Transactions.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            field.setAccessible(true);
            lookup.put(field.getName(), field);
            lookup.put(field.getName().toLowerCase(Locale.ROOT), field);
        }
        return Collections.unmodifiableMap(lookup);
    }

    private void writeChargeSummaryColumnValue(Row row, int colIdx, StatusDisplayColumn column, ChargeSummaryRow summaryRow, SummaryExcelStyles styles, Date reportReconDate) {
        Object value = extractChargeSummaryColumnValue(column, summaryRow, reportReconDate);

        if (isAmountStatusField(column.field()) && value instanceof Number numberValue) {
            createAmount(row, colIdx, numberValue.doubleValue(), styles.amount);
            return;
        }

        if (value instanceof Date dateValue) {
            createCell(row, colIdx, safeFormatDate(dateValue), null);
            return;
        }

        if (value instanceof Number numberValue) {
            createCell(row, colIdx, numberValue.longValue(), null);
            return;
        }

        createCell(row, colIdx, Objects.toString(value, ""), null);
    }

    private Object extractChargeSummaryColumnValue(StatusDisplayColumn column, ChargeSummaryRow summaryRow, Date reportReconDate) {
        if (column != null && "template".equalsIgnoreCase(column.type())) {
            return renderTemplate(column.template(), field -> rawChargeSummaryFieldValue(field, summaryRow, reportReconDate));
        }

        return rawChargeSummaryFieldValue(column == null ? "" : column.field(), summaryRow, reportReconDate);
    }

    private Object rawChargeSummaryFieldValue(String field, ChargeSummaryRow summaryRow, Date reportReconDate) {
        return switch (field == null ? "" : field.trim()) {
            case "reconDate", "tranDate", "valueDate" -> summaryRow.reconDate();
            case "tranParticular", "tranRemarks", "status" -> summaryRow.narration();
            case "source" -> summaryRow.source();
            case "tranAmount", "absoluteValue", "totalAmount", "commissionAmount", "feeAmount" -> summaryRow.amount();
            case "aging" -> getAgeInDays(summaryRow.reconDate(), reportReconDate);
            default -> "";
        };
    }

    private String resolveChargeSource(Transactions tx) {
        if (tx == null || tx.getSource() == null) {
            return "UNKNOWN";
        }
        return tx.getSource().name();
    }

    private String renderStatusTemplate(String template, Transactions tx, boolean useSignedAmounts, Date reportReconDate) {
        if (template == null || template.isBlank()) {
            return "";
        }

        Matcher matcher = Pattern.compile("(?i)(?:(SOURCE|DESTINATION|BRIDGE))?\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}")
                .matcher(template);
        StringBuffer rendered = new StringBuffer();
        while (matcher.find()) {
            String requestedSource = matcher.group(1);
            String field = matcher.group(2);
            String replacement = formatTemplateValue(resolveStatusTemplateValue(requestedSource, field, tx, useSignedAmounts, reportReconDate));
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(rendered);
        return rendered.toString().trim();
    }

    private Object resolveStatusTemplateValue(
            String requestedSource,
            String field,
            Transactions tx,
            boolean useSignedAmounts,
            Date reportReconDate
    ) {
        if (requestedSource == null || requestedSource.isBlank()) {
            return rawStatusFieldValue(field, tx, useSignedAmounts, reportReconDate);
        }

        Transactions relatedTx = findTemplateSourceTransaction(tx, requestedSource);
        if (relatedTx == null) {
            return "";
        }

        return rawStatusFieldValue(field, relatedTx, useSignedAmounts, reportReconDate);
    }

    private Transactions findTemplateSourceTransaction(Transactions tx, String requestedSource) {
        SourceType sourceType = resolveTemplateSourceType(requestedSource);
        if (tx == null || sourceType == null) {
            return null;
        }

        String normalizedCurrentRrn = normalizeRrnForComparison(tx.getRrn());
        if (normalizedCurrentRrn.isBlank()) {
            return null;
        }

        List<Transactions> candidates = getTemplateSourceCandidates(tx, sourceType, normalizedCurrentRrn);
        if (candidates.isEmpty()) {
            return null;
        }

        String currentRrn = tx.getRrn() == null ? "" : tx.getRrn().trim();
        for (Transactions candidate : candidates) {
            if (currentRrn.equals(candidate.getRrn() == null ? "" : candidate.getRrn().trim())) {
                return candidate;
            }
        }

        return candidates.get(0);
    }

    private List<Transactions> getTemplateSourceCandidates(Transactions tx, SourceType sourceType, String normalizedRrn) {
        if (normalizedRrn == null || normalizedRrn.isBlank()) {
            return Collections.emptyList();
        }

        TemplateSourceCacheEntry cacheEntry = getTemplateSourceCacheEntry(tx, sourceType);
        return cacheEntry.transactionsByNormalizedRrn().getOrDefault(normalizedRrn, Collections.emptyList());
    }

    private TemplateSourceCacheEntry getTemplateSourceCacheEntry(Transactions tx, SourceType sourceType) {
        if (tx == null || tx.getGlMaintenance() == null || tx.getReconDate() == null || sourceType == null) {
            return TemplateSourceCacheEntry.empty();
        }

        Long sessionId = tx.getSession() != null ? tx.getSession().getId() : null;
        TemplateSourceCacheKey cacheKey = new TemplateSourceCacheKey(
                tx.getGlMaintenance().getId(),
                tx.getReconDate(),
                sourceType,
                sessionId
        );

        return templateSourceCache.get().computeIfAbsent(cacheKey, ignored -> buildTemplateSourceCacheEntry(tx, sourceType, sessionId));
    }

    private TemplateSourceCacheEntry buildTemplateSourceCacheEntry(Transactions tx, SourceType sourceType, Long sessionId) {
        List<Transactions> transactions = loadTemplateSourceTransactions(tx, sourceType, sessionId);
        if (transactions.isEmpty()) {
            return TemplateSourceCacheEntry.empty();
        }

        Map<String, List<Transactions>> grouped = new HashMap<>();
        for (Transactions candidate : transactions) {
            String normalizedRrn = normalizeRrnForComparison(candidate.getRrn());
            if (normalizedRrn.isBlank()) {
                continue;
            }
            grouped.computeIfAbsent(normalizedRrn, ignored -> new ArrayList<>()).add(candidate);
        }

        return new TemplateSourceCacheEntry(grouped);
    }

    private List<Transactions> loadTemplateSourceTransactions(Transactions tx, SourceType sourceType, Long sessionId) {
        if (tx == null || tx.getGlMaintenance() == null || tx.getReconDate() == null || sourceType == null) {
            return Collections.emptyList();
        }

        List<Transactions> transactions = sessionId != null
                ? transactionsRepository.findByGlMaintenanceAndReconDateAndSourceAndSessionId(tx.getGlMaintenance(), tx.getReconDate(), sourceType, sessionId)
                : transactionsRepository.findByGlMaintenanceAndReconDateAndSource(tx.getGlMaintenance(), tx.getReconDate(), sourceType);
        return filterTransactionsByBranch(transactions, null);
    }

    private SourceType resolveTemplateSourceType(String requestedSource) {
        if (requestedSource == null || requestedSource.isBlank()) {
            return null;
        }
        try {
            return SourceType.valueOf(requestedSource.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            log.debug("Unsupported template source qualifier '{}'", requestedSource, exception);
            return null;
        }
    }

    private void clearTemplateSourceCache() {
        templateSourceCache.remove();
    }

    private void clearStatusTransactionsCache() {
        statusTransactionsCache.remove();
    }

    private String normalizeRrnForComparison(String rrn) {
        if (rrn == null) {
            return "";
        }

        String trimmed = rrn.trim();
        if (trimmed.isEmpty()) {
            return "";
        }

        String normalized = trimmed.replaceFirst("0+$", "");
        return normalized.isEmpty() ? trimmed : normalized;
    }

    private String renderTemplate(String template, java.util.function.Function<String, Object> resolver) {
        if (template == null || template.isBlank()) {
            return "";
        }

        Matcher matcher = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*}}").matcher(template);
        StringBuffer rendered = new StringBuffer();
        while (matcher.find()) {
            String field = matcher.group(1);
            String replacement = formatTemplateValue(resolver.apply(field));
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(rendered);
        return rendered.toString().trim();
    }

    private String formatTemplateValue(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Date dateValue) {
            return safeFormatDate(dateValue);
        }
        if (value instanceof Number numberValue) {
            return BigDecimal.valueOf(numberValue.doubleValue()).stripTrailingZeros().toPlainString();
        }
        return Objects.toString(value, "");
    }

    private String resolveStatusColumnHeader(String field) {
        return switch (field == null ? "" : field.trim()) {
            case "glNumber" -> "GL Number";
            case "glName" -> "GL Name";
            case "glCurrency" -> "GL Currency";
            case "reconDate" -> "Date";
            case "tranDate" -> "Transaction Date";
            case "valueDate" -> "Value Date";
            case "rrn" -> "Ref No";
            case "refNum" -> "Reference";
            case "tranId" -> "Transaction ID";
            case "tranParticular" -> "Narration";
            case "tranRemarks" -> "Remarks";
            case "status" -> "Status";
            case "tranType" -> "Type";
            case "tranAmount" -> "Amount";
            case "absoluteValue" -> "Signed Amount";
            case "totalAmount" -> "Total Amount";
            case "commissionAmount" -> "Commission";
            case "feeAmount" -> "Fee";
            case "exceptionReason" -> "Exception Reason";
            case "uniqueRef" -> "Unique Ref";
            case "correspondingRef" -> "Corresponding Ref";
            case "phoneNumber" -> "Phone Number";
            case "customerAccount" -> "Customer Account";
            case "solId" -> "Sol ID";
            case "sessionName" -> "Session Name";
            case "columnA" -> "Column A";
            case "columnB" -> "Column B";
            case "columnC" -> "Column C";
            case "columnD" -> "Column D";
            case "columnE" -> "Column E";
            case "columnF" -> "Column F";
            case "columnG" -> "Column G";
            case "columnH" -> "Column H";
            case "columnI" -> "Column I";
            case "columnJ" -> "Column J";
            case "columnK" -> "Column K";
            case "columnL" -> "Column L";
            case "columnM" -> "Column M";
            case "columnN" -> "Column N";
            case "columnO" -> "Column O";
            case "columnP" -> "Column P";
            case "columnQ" -> "Column Q";
            case "columnR" -> "Column R";
            case "columnS" -> "Column S";
            case "columnT" -> "Column T";
            case "columnU" -> "Column U";
            case "columnV" -> "Column V";
            case "columnW" -> "Column W";
            case "columnX" -> "Column X";
            case "columnY" -> "Column Y";
            case "columnZ" -> "Column Z";
            case "aging" -> "Aging";
            default -> capitalize(field.replace("_", " "));
        };
    }

    private void accumulateChargeTotals(Map<ChargeSummaryKey, Double> chargeTotalsByReconDate, List<Transactions> charges, boolean useSignedAmounts) {
        if (charges == null || charges.isEmpty()) {
            return;
        }

        for (Transactions charge : deduplicateTransactions(charges)) {
            Date chargeReconDate = charge.getReconDate() != null ? charge.getReconDate() : charge.getTranDate();
            if (chargeReconDate == null) {
                continue;
            }

            double amount = useSignedAmounts ? toSignedAmount(charge)
                    : (charge.getTranAmount() != null ? charge.getTranAmount().doubleValue() : 0.0);
            chargeTotalsByReconDate.merge(new ChargeSummaryKey(chargeReconDate, resolveChargeSource(charge)), amount, Double::sum);
        }
    }

    private List<Transactions> deduplicateTransactions(List<Transactions> transactions) {
        Map<String, Transactions> uniqueTransactions = new LinkedHashMap<>();
        for (Transactions transaction : transactions) {
            String key = transaction.getId() != null
                    ? "ID_" + transaction.getId()
                    : String.join(
                    "_",
                    Objects.toString(transaction.getRrn(), ""),
                    Objects.toString(transaction.getStatus(), ""),
                    Objects.toString(transaction.getReconDate(), ""),
                    Objects.toString(transaction.getTranAmount(), "")
            );
            uniqueTransactions.putIfAbsent(key, transaction);
        }
        return new ArrayList<>(uniqueTransactions.values());
    }

    private int writeChargesSummarySection(
            Sheet sheet,
            int rowIdx,
            Map<ChargeSummaryKey, Double> chargeTotalsByReconDate,
            List<StatusDisplayColumn> displayColumns,
            SummaryExcelStyles styles,
            Date reportReconDate
    ) {
        List<StatusDisplayColumn> resolvedColumns = (displayColumns == null || displayColumns.isEmpty()) ? DEFAULT_STATUS_COLUMNS : displayColumns;

        Row titleRow = sheet.createRow(rowIdx++);
        for (int column = 0; column < resolvedColumns.size(); column++) {
            createCell(titleRow, column, column == 0 ? "CHARGES SUMMARY" : "", styles.sectionHeader);
        }
        sheet.addMergedRegion(new CellRangeAddress(titleRow.getRowNum(), titleRow.getRowNum(), 0, Math.max(resolvedColumns.size() - 1, 0)));

        Row header = sheet.createRow(rowIdx++);
        for (int colIdx = 0; colIdx < resolvedColumns.size(); colIdx++) {
            createCell(header, colIdx, resolvedColumns.get(colIdx).label(), styles.tableHeader);
        }
        applyStatusColumnWidths(sheet, resolvedColumns);

        double grandTotal = 0.0;
        for (Map.Entry<ChargeSummaryKey, Double> chargeEntry : chargeTotalsByReconDate.entrySet()) {
            Row chargeRow = sheet.createRow(rowIdx++);
            ChargeSummaryRow summaryRow = new ChargeSummaryRow(
                    chargeEntry.getKey().reconDate(),
                    "Charges for " + safeFormatDate(chargeEntry.getKey().reconDate()) + " (" + chargeEntry.getKey().source() + ")",
                    chargeEntry.getValue(),
                    chargeEntry.getKey().source()
            );
            for (int colIdx = 0; colIdx < resolvedColumns.size(); colIdx++) {
                writeChargeSummaryColumnValue(chargeRow, colIdx, resolvedColumns.get(colIdx), summaryRow, styles, reportReconDate);
            }
            grandTotal += chargeEntry.getValue();
        }

        Row totalRow = sheet.createRow(rowIdx++);
        ChargeSummaryRow totalSummaryRow = new ChargeSummaryRow(null, "Charges Total", grandTotal, "ALL");
        for (int colIdx = 0; colIdx < resolvedColumns.size(); colIdx++) {
            writeChargeSummaryColumnValue(totalRow, colIdx, resolvedColumns.get(colIdx), totalSummaryRow, styles, reportReconDate);
        }

        return rowIdx + 1;
    }

    private List<Transactions> findRelatedChargesByRrns(
            GlMaintenance gl,
            SourceType sourceType,
            Date reconDate,
            List<String> rrns,
            Long sessionId
    ) {
        if (rrns == null || rrns.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> chargeStatuses = getChargeStatuses(gl.getId(), sourceType);
        if (chargeStatuses.isEmpty()) {
            return Collections.emptyList();
        }

        List<Transactions> charges = sessionId != null
                ? transactionsRepository.findTransactionsByStatusRrnReconDateAndGlAndSession(
                        chargeStatuses,
                        rrns,
                        reconDate,
                        gl.getId(),
                        sourceType,
                        sessionId
                )
                : transactionsRepository.findTransactionsByStatusRrnReconDateAndGl(
                        chargeStatuses,
                        rrns,
                        reconDate,
                        gl.getId(),
                        sourceType
                );
        return filterTransactionsByBranch(charges, null);
    }

    private List<Transactions> findRelatedChargesByTransactions(
            GlMaintenance gl,
            SourceType sourceType,
            Date reconDate,
            List<Transactions> transactions,
            boolean includePending,
            Long sessionId
    ) {
        List<String> rrns = transactions.stream()
                .map(Transactions::getRrn)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        if (rrns.isEmpty()) {
            return Collections.emptyList();
        }

        List<String> chargeStatuses = getChargeStatuses(gl.getId(), sourceType);
        if (chargeStatuses.isEmpty()) {
            return Collections.emptyList();
        }

        // Keep related-charge lookup anchored on charge statuses at the selected recon date.
        // Pending scope affects the base records, not how charge records are identified.
        return sessionId != null
                ? transactionsRepository.findTransactionsByStatusRrnReconDateAndGlAndSession(
                        chargeStatuses,
                        rrns,
                        reconDate,
                        gl.getId(),
                        sourceType,
                        sessionId
                )
                : transactionsRepository.findTransactionsByStatusRrnReconDateAndGl(
                        chargeStatuses,
                        rrns,
                        reconDate,
                        gl.getId(),
                        sourceType
                );
    }

    private List<String> getChargeStatuses(Long glId, SourceType sourceType) {
        return chargeIdentifierRepository.findByGlMaintenance_IdAndSourceType(glId, sourceType).stream()
                .map(ChargeIdentifier::getConditions)
                .map(this::extractChargeStatus)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    private String extractChargeStatus(String conditions) {
        try {
            JsonNode node = objectMapper.readTree(conditions);
            JsonNode statusNode = node.get("status");
            if (statusNode == null || statusNode.asText().isBlank()) {
                return null;
            }
            return statusNode.asText();
        } catch (Exception e) {
            log.error("Error parsing charge identifier", e);
            return null;
        }
    }

    private void createCell(Row row, int col, long value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }


    private void createCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private void createAmount(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(normalizeSummaryValue(value));
        if (style != null) cell.setCellStyle(style);
    }

    private double normalizeSummaryValue(double value) {
        if (!Double.isFinite(value)) {
            return value;
        }
        if (Math.abs(value) < SUMMARY_EPSILON) {
            return 0.0;
        }
        return value;
    }

    private String safeFormatDate(Date date) {
        return date == null ? "" : new SimpleDateFormat("dd/MM/yyyy").format(date);
    }

    private record RenderedExpression(int nextRow, String formula, double value) {}

    private record ConfiguredStatusSection(
            String statusName,
            SourceType sourceType,
            boolean includePending,
            boolean includeCharges,
            String chargeMode,
            String inlineChargeField,
            boolean splitCreditsDebits,
            String creditDebit,
            List<StatusDisplayColumn> displayColumns,
            String chargeBasisStatusId,
            String chargeBasisStatusName,
            boolean outstandingOnly,
            boolean useOriginalAmount
    ) {
        String displayStatusName() {
            if (creditDebit == null || creditDebit.isBlank()) {
                return statusName;
            }
            return creditDebit + " " + statusName;
        }

        boolean usesInlineCharges() {
            return includeCharges && "INLINE_COLUMN".equalsIgnoreCase(chargeMode);
        }
    }

    private record OutputCellRef(int rowNumber, int columnIndex) {
        String excelAddress() {
            return CellReference.convertNumToColString(columnIndex) + rowNumber;
        }
    }

    private record SummaryMetricCell(String label, double value, CellStyle style) {}

    private record SummaryColumnData(String glNumber, String glName, List<SummaryMetricCell> metrics) {}

    private record TemplateSourceCacheKey(Long glMaintenanceId, Date reconDate, SourceType sourceType, Long sessionId) {}

    private record TemplateSourceCacheEntry(Map<String, List<Transactions>> transactionsByNormalizedRrn) {
        private static TemplateSourceCacheEntry empty() {
            return new TemplateSourceCacheEntry(Collections.emptyMap());
        }
    }

    public record StatusDisplayColumn(String field, String label, String type, String template) {}

    private record DerivedSourceSegment(String source, String operator) {}

    private record ChargeSummaryRow(Date reconDate, String narration, double amount, String source) {}

    private record ChargeSummaryKey(Date reconDate, String source) {}

}
