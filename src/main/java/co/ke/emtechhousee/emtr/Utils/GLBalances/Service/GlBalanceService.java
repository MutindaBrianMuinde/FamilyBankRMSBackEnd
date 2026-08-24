package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceBulkActionFailure;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceBulkActionResult;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceRequestDTO;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceResponseDTO;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceSkippedRow;
import co.ke.emtechhousee.emtr.Utils.GLBalances.DTO.ManualBalanceUploadSummary;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
@Slf4j
public class GlBalanceService {

    private final GLBalanceRepository glBalanceRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private final UserRepository userRepository;
    private final FileConfigRepository fileConfigRepository;
    private final ReconBranchesRepository reconBranchesRepository;
    private final CurrencyRepository currencyRepository;
    private final AuditTrailProvider audit;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName())
                .orElse(email);
    }

    @Transactional
    public void saveGlBalances(List<GLBalance> glBalances) {
        if (glBalances.isEmpty()) return;

        log.info("Persisting {} GL balances", glBalances.size());
        for (GLBalance incoming : glBalances) {
            findExisting(incoming)
                    .ifPresentOrElse(existing -> {
                        existing.setOpeningBalance(incoming.getOpeningBalance() != null ? incoming.getOpeningBalance() : existing.getOpeningBalance());
                        existing.setClosingBalance(incoming.getClosingBalance() != null ? incoming.getClosingBalance() : existing.getClosingBalance());
                        existing.setGlMaintenance(incoming.getGlMaintenance());
                        existing.setModuleType(incoming.getModuleType());
                        existing.setFileType(incoming.getFileType());
                        existing.setTag(incoming.getTag());
                        existing.setSettled(incoming.getSettled());
                        glBalanceRepository.save(existing);
                        log.debug("Updated GLBalance id={} glAccount={} session={}",
                                existing.getId(), existing.getGlAccount(),
                                existing.getSession() != null ? existing.getSession().getSessionName() : "none");
                    }, () -> {
                        glBalanceRepository.save(incoming);
                    });
        }
    }

    @Async("glBalanceExecutor")
    @Transactional
    public CompletableFuture<Void> saveBalances(List<GLBalance> glBalances) {
        try {
            saveGlBalances(glBalances);
            return CompletableFuture.completedFuture(null);
        } catch (Exception e) {
            log.error("Async GL balance save failed for {} balances", glBalances.size(), e);
            return CompletableFuture.failedFuture(e);
        }
    }

    private Optional<GLBalance> findExisting(GLBalance incoming) {

        if (incoming.getBranch() != null) {
            if (incoming.getSession() != null) {
                return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSession_Id(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getBranch().getId(), incoming.getCurrency().getId(), incoming.getSession().getId());
            }
            return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceTypeAndBranch_IdAndCurrency_IdAndSessionIsNull(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getBranch().getId(), incoming.getCurrency().getId());
        }

        if (incoming.getSourceType() == SourceType.OTHER) {
            String customSource = normalizeCustomSourceValue(incoming.getCustomSource());
            if (incoming.getSession() != null) {
                return glBalanceRepository.findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSession(incoming.getGlAccount(), incoming.getReconDate(), incoming.getSourceType(), customSource, incoming.getSession());
            }
            return glBalanceRepository.findByGlAccountAndReconDateAndSourceTypeAndNormalizedCustomSourceAndSessionIsNull(incoming.getGlAccount(), incoming.getReconDate(), incoming.getSourceType(), customSource);
        }

        if ((incoming.getFileType() != null && !incoming.getFileType().isBlank())
                || (incoming.getTag() != null && !incoming.getTag().isBlank())) {
            List<GLBalance> candidates = incoming.getSession() != null ? glBalanceRepository.findAllByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getSession().getId())
                    : glBalanceRepository.findAllByGlMaintenance_IdAndReconDateAndSourceType(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType());

            String incomingType = incoming.getFileType() == null ? "" : incoming.getFileType().trim().toLowerCase();
            String incomingTag = incoming.getTag() == null ? "" : incoming.getTag().trim().toLowerCase();

            return candidates.stream()
                    .filter(existing -> {
                        String existingType = existing.getFileType() == null ? "" : existing.getFileType().trim().toLowerCase();
                        String existingTag = existing.getTag() == null ? "" : existing.getTag().trim().toLowerCase();
                        return existingType.equals(incomingType) && existingTag.equals(incomingTag);
                    })
                    .findFirst();
        }

        if (incoming.getSession() != null) {
            return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceTypeAndSession_Id(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType(), incoming.getSession().getId());
        }
        return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(incoming.getGlMaintenance().getId(), incoming.getReconDate(), incoming.getSourceType());
    }

    @Transactional
    public EntityResponse<ManualBalanceResponseDTO> manuallyInsertBalance(ManualBalanceRequestDTO request) throws ParseException {
        GLBalance incoming = buildBalanceFromRequest(request);

        if (findExistingForManualSource(incoming).isPresent()) {
            throw new DuplicateKeyException(buildSourceConflictMessage(incoming));
        }


        GLBalance savedBalance = glBalanceRepository.save(incoming);

        audit.log(SYSTEM_MODULES.GL_BALANCE, AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Balance added succesfully for gl" + savedBalance.getGlAccount() + "recon date" + request.getReconDate() + "source type" + request.getSourceType());


        return EntityResponse.<ManualBalanceResponseDTO>builder()
                .message("Balance saved successfully")
                .entity(toManualBalanceResponse(savedBalance))
                .statusCode(200)
                .reconStatus(true)
                .reconDate(savedBalance.getReconDate())
                .build();
    }

    @Transactional
    public ManualBalanceResponseDTO updateManualBalance(Long id, ManualBalanceRequestDTO request) throws ParseException {
        GLBalance existing = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        GLBalance incoming = buildBalanceFromRequest(request);
        Optional<GLBalance> duplicate = findExistingForManualSource(incoming);

        if (duplicate.isPresent() && !Objects.equals(duplicate.get().getId(), existing.getId())) {
            throw new DuplicateKeyException(buildSourceConflictMessage(incoming));
        }

        existing.setGlAccount(incoming.getGlAccount());
        existing.setGlMaintenance(incoming.getGlMaintenance());
        existing.setModuleType(incoming.getModuleType());
        existing.setReconDate(incoming.getReconDate());
        existing.setSourceType(incoming.getSourceType());
        existing.setSession(incoming.getSession());
        existing.setBranch(incoming.getBranch());
        existing.setCurrency(incoming.getCurrency());
        existing.setCustomSource(incoming.getCustomSource());
        existing.setTag(incoming.getTag());
        existing.setOpeningBalance(incoming.getOpeningBalance());
        existing.setClosingBalance(incoming.getClosingBalance());
        existing.setApprovalStatus(GLBalance.ApprovalStatus.PENDING);
        existing.setReason(null);
        existing.setVerifiedBy(null);
        existing.setStatus(false);
        existing.setUpdatedBy(getFullNameOrEmail());

        GLBalance updated = glBalanceRepository.save(existing);
        audit.log(SYSTEM_MODULES.GL_BALANCE, AuditEventType.UPDATE, AuditEventStatus.SUCCESS, null, "Balance updated successfully for gl" + updated.getGlAccount() + "recon date" + request.getReconDate() + "source type" + request.getSourceType());

        return toManualBalanceResponse(updated);
    }

    @Transactional
    public ManualBalanceResponseDTO getManualBalanceById(Long id) {
        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));
        return toManualBalanceResponse(balance);
    }

    @Transactional
    public Page<ManualBalanceResponseDTO> getManualBalances(Pageable pageable) {
        return glBalanceRepository.findByManuallyInsertedTrue(pageable)
                .map(this::toManualBalanceResponse);
    }

    @Transactional
    public Page<ManualBalanceResponseDTO> getManualBalancesByApprovalStatus(GLBalance.ApprovalStatus approvalStatus, Long moduleTypeId, String search, Pageable pageable) {
        String normalizedSearch = (search == null || search.isBlank()) ? null : search.trim();
        return glBalanceRepository.findByManuallyInsertedTrueAndApprovalStatusFiltered(approvalStatus, moduleTypeId, normalizedSearch, pageable)
                .map(this::toManualBalanceResponse);
    }

    @Transactional
    public ManualBalanceResponseDTO approveManualBalance(Long id) {
        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        if (balance.getApprovalStatus() != GLBalance.ApprovalStatus.PENDING) {
            throw new ResourceNotFoundException("Only pending manual balances can be approved");
        }

        String checker = getFullNameOrEmail();
        balance.setApprovalStatus(GLBalance.ApprovalStatus.APPROVED);
        balance.setStatus(true);
        balance.setVerifiedBy(checker);
        balance.setUpdatedBy(checker);

        log.info("Manual balance approved for id={} by={}", balance.getId(), checker);
        return toManualBalanceResponse(glBalanceRepository.save(balance));
    }

    @Transactional
    public ManualBalanceResponseDTO rejectManualBalance(Long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason is required and cannot be empty");
        }

        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        if (balance.getApprovalStatus() != GLBalance.ApprovalStatus.PENDING) {
            throw new ResourceNotFoundException("Only pending manual balances can be rejected");
        }

        String checker = getFullNameOrEmail();
        balance.setApprovalStatus(GLBalance.ApprovalStatus.REJECTED);
        balance.setReason(reason.trim());
        balance.setVerifiedBy(checker);
        balance.setUpdatedBy(checker);
        balance.setStatus(false);

        log.info("Manual balance rejected for id={} by={}", balance.getId(), checker);
        return toManualBalanceResponse(glBalanceRepository.save(balance));
    }

    @Transactional
    public ManualBalanceBulkActionResult bulkApproveManualBalances(List<Long> ids) {
        return processBulkManualBalanceAction(ids, this::approveManualBalance);
    }

    @Transactional
    public ManualBalanceBulkActionResult bulkRejectManualBalances(List<Long> ids, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason is required and cannot be empty");
        }
        return processBulkManualBalanceAction(ids, id -> rejectManualBalance(id, reason));
    }

    private ManualBalanceBulkActionResult processBulkManualBalanceAction(
            List<Long> ids, Function<Long, ManualBalanceResponseDTO> action
    ) {
        Set<Long> processed = new LinkedHashSet<>();
        List<ManualBalanceBulkActionFailure> failures = new ArrayList<>();
        int succeeded = 0;

        for (Long id : ids) {
            if (id == null || !processed.add(id)) {
                continue;
            }
            try {
                action.apply(id);
                succeeded++;
            } catch (Exception e) {
                failures.add(new ManualBalanceBulkActionFailure(id, e.getMessage()));
            }
        }

        String message = String.format("%d of %d balances processed successfully", succeeded, processed.size());
        return new ManualBalanceBulkActionResult(processed.size(), succeeded, failures.size(), message, failures);
    }

    @Transactional
    public void deleteManualBalance(Long id) {
        GLBalance balance = glBalanceRepository.findByIdAndManuallyInsertedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Balance not found with id: " + id));

        balance.setDeletedBy(getFullNameOrEmail());
        glBalanceRepository.delete(balance);
        log.info("Manual balance deleted for id={} gl={} reconDate={} sourceType={}",
                balance.getId(),
                balance.getGlAccount(),
                formatReconDate(balance.getReconDate()),
                balance.getSourceType());
    }
    public Optional<GLBalance> findByGlMaintenanceIdAndReconDateAndSourceTypeOptionl(Long glId,Date reconDate,SourceType sourceType) {
              return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(
                glId,reconDate,sourceType
        );
    }

    private static final List<String> BULK_HEADER_RECON_DATE = List.of("recon date", "date");
    private static final List<String> BULK_HEADER_SOURCE_TYPE = List.of("source type", "source");
    private static final List<String> BULK_HEADER_CUSTOM_SOURCE = List.of("custom source", "assigned balance name");
    private static final List<String> BULK_HEADER_OPENING_BALANCE = List.of("opening balance");
    private static final List<String> BULK_HEADER_CLOSING_BALANCE = List.of("closing balance");
    private static final List<String> BULK_HEADER_SESSION = List.of("session", "session name");
    private static final List<String> BULK_HEADER_BRANCH = List.of("branch", "branch code");
    private static final List<String> BULK_HEADER_CURRENCY = List.of("currency", "currency name");
    private static final List<String> BULK_HEADER_FILE_TAG = List.of("file tag", "filetag");
    private static final List<String> BULK_HEADER_FILE_TYPE = List.of("file type", "filetype");

    @Transactional
    public ManualBalanceUploadSummary bulkUploadManualBalances(
            MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb
    ) {
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + glMaintenanceId));

        if (!Objects.equals(glMaintenance.getModuleType().getId(), moduleTypeId)) {
            throw new IllegalArgumentException("Selected GL account does not belong to the selected module type");
        }

        List<ManualBalanceSkippedRow> skippedRows = new ArrayList<>();
        int totalRows = 0;
        int totalProcessed = 0;
        double totalOpening = 0;
        double totalClosing = 0;
        Map<SourceType, List<FileConfig>> fileConfigsBySourceType = new HashMap<>();

        try (Workbook workbook = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                return new ManualBalanceUploadSummary(0, 0, 0, 0d, 0d, "File has no rows", List.of());
            }

            Map<String, Integer> columnMap = buildBulkColumnIndexMap(rowIterator.next());

            Integer reconDateIdx = findBulkColumn(columnMap, BULK_HEADER_RECON_DATE);
            Integer sourceTypeIdx = findBulkColumn(columnMap, BULK_HEADER_SOURCE_TYPE);
            Integer customSourceIdx = findBulkColumn(columnMap, BULK_HEADER_CUSTOM_SOURCE);
            Integer openingIdx = findBulkColumn(columnMap, BULK_HEADER_OPENING_BALANCE);
            Integer closingIdx = findBulkColumn(columnMap, BULK_HEADER_CLOSING_BALANCE);
            Integer sessionIdx = findBulkColumn(columnMap, BULK_HEADER_SESSION);
            Integer branchIdx = findBulkColumn(columnMap, BULK_HEADER_BRANCH);
            Integer currencyIdx = findBulkColumn(columnMap, BULK_HEADER_CURRENCY);
            Integer fileTagIdx = findBulkColumn(columnMap, BULK_HEADER_FILE_TAG);
            Integer fileTypeIdx = findBulkColumn(columnMap, BULK_HEADER_FILE_TYPE);

            if (reconDateIdx == null || sourceTypeIdx == null) {
                return new ManualBalanceUploadSummary(0, 0, 0, 0d, 0d,
                        "Could not locate required headers (Recon Date, Source Type)", List.of());
            }

            while (rowIterator.hasNext()) {
                Row row = rowIterator.next();
                int rowNumber = row.getRowNum() + 1;

                if (isBulkRowBlank(row)) {
                    continue;
                }
                totalRows++;

                String reconDateRaw = getBulkCellString(row.getCell(reconDateIdx));
                String sourceTypeRaw = getBulkCellString(row.getCell(sourceTypeIdx));
                String customSource = customSourceIdx != null ? getBulkCellString(row.getCell(customSourceIdx)) : null;
                Double openingBalance = openingIdx != null ? getBulkCellDecimal(row.getCell(openingIdx)) : null;
                Double closingBalance = closingIdx != null ? getBulkCellDecimal(row.getCell(closingIdx)) : null;
                String sessionName = sessionIdx != null ? getBulkCellString(row.getCell(sessionIdx)) : null;
                String branchCode = branchIdx != null ? getBulkCellString(row.getCell(branchIdx)) : null;
                String currencyName = currencyIdx != null ? getBulkCellString(row.getCell(currencyIdx)) : null;
                String fileTag = fileTagIdx != null ? getBulkCellString(row.getCell(fileTagIdx)) : null;
                String fileType = fileTypeIdx != null ? getBulkCellString(row.getCell(fileTypeIdx)): null;

                Date reconDate = parseBulkReconDate(row.getCell(reconDateIdx));
                if (reconDate == null) {
                    skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                            "Invalid or missing recon date: " + reconDateRaw));
                    continue;
                }

                SourceType sourceType;
                try {
                    sourceType = SourceType.valueOf(sourceTypeRaw == null ? "" : sourceTypeRaw.trim().toUpperCase());
                } catch (IllegalArgumentException e) {
                    skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                            "Invalid source type: " + sourceTypeRaw));
                    continue;
                }

                String normalizedCustomSource = normalizeOptionalText(customSource);
                if (sourceType == SourceType.OTHER && normalizedCustomSource == null) {
                    skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                            "Custom Source is required when Source Type is OTHER"));
                    continue;
                }

                if (openingBalance == null && closingBalance == null) {
                    skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                            "At least one of Opening Balance or Closing Balance must be provided"));
                    continue;
                }

                ModuleSession session = null;
                if (sessionName != null && !sessionName.isBlank()) {
                    session = moduleSessionRepository
                            .findFirstByModuleType_IdAndSessionNameIgnoreCase(moduleTypeId, sessionName.trim())
                            .orElse(null);
                    if (session == null) {
                        skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                                "Session '" + sessionName + "' not found for the selected module"));
                        continue;
                    }
                }

                ReconBranches branch = null;
                if (branchCode != null && !branchCode.isBlank()) {
                    String formattedBranchCode = ReconHelperMethods.formatBranch(branchCode.trim());
                    branch = reconBranchesRepository.findByBranchCode(formattedBranchCode).orElse(null);
                    if (branch == null) {
                        skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                                "Branch '" + branchCode + "' not found"));
                        continue;
                    }
                }

                Currency currency = null;
                if (currencyName != null && !currencyName.isBlank()) {
                    currency = currencyRepository.findFirstByCurrencyNameIgnoreCase(currencyName.trim()).orElse(null);
                    if (currency == null) {
                        skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                                "Currency '" + currencyName + "' not found"));
                        continue;
                    }
                }

                List<FileConfig> fileConfigsForSourceType = fileConfigsBySourceType.computeIfAbsent(
                        sourceType, st -> fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(glMaintenanceId, st));

                String resolvedFileTag = normalizeOptionalText(fileTag);
                FileConfig resolvedFileConfig;
                if (resolvedFileTag != null) {
                    resolvedFileConfig = matchFileConfig(fileConfigsForSourceType, resolvedFileTag);
                } else if (!fileConfigsForSourceType.isEmpty()) {
                    resolvedFileConfig = fileConfigsForSourceType.get(0);
                    resolvedFileTag = resolvedFileConfig.getFileName();
                } else {
                    resolvedFileConfig = null;
                }

                GLBalance incoming = GLBalance.builder()
                        .glAccount(glMaintenance.getGlNumber())
                        .glMaintenance(glMaintenance)
                        .moduleType(glMaintenance.getModuleType())
                        .sourceType(sourceType)
                        .reconDate(reconDate)
                        .session(session)
                        .branch(branch)
                        .currency(currency)
                        .customSource(normalizedCustomSource)
                        .tag(resolvedFileTag)
                        .fileConfig(resolvedFileConfig)
                        .openingBalance(openingBalance)
                        .closingBalance(closingBalance)
                        .manuallyInserted(true)
                        .status(false)
                        .fileType(fileType)
                        .approvalStatus(GLBalance.ApprovalStatus.PENDING)
                        .requestedBy(getFullNameOrEmail())
                        .createdBy(getFullNameOrEmail())
                        .build();

                if (findExistingForManualSource(incoming).isPresent()) {
                    skippedRows.add(new ManualBalanceSkippedRow(rowNumber, glMaintenance.getGlNumber(), reconDateRaw,
                            "A manual balance already exists for this GL/source combination"));
                    continue;
                }

                if (saveToDb) {
                    glBalanceRepository.save(incoming);
                }

                totalProcessed++;
                if (openingBalance != null) totalOpening += openingBalance;
                if (closingBalance != null) totalClosing += closingBalance;
            }
        } catch (IOException e) {
            log.error("Error reading manual balance bulk upload file", e);
            return new ManualBalanceUploadSummary(0, 0, 0, 0d, 0d,
                    "Failed to read file: " + e.getMessage(), List.of());
        }

        String message = saveToDb
                ? String.format("%d of %d rows saved successfully", totalProcessed, totalRows)
                : String.format("%d of %d rows previewed successfully", totalProcessed, totalRows);

        return new ManualBalanceUploadSummary(totalRows, totalProcessed, skippedRows.size(), totalOpening, totalClosing, message, skippedRows);
    }

    private Map<String, Integer> buildBulkColumnIndexMap(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();
        for (Cell cell : headerRow) {
            String header = getBulkCellString(cell);
            if (header != null && !header.isBlank()) {
                map.put(header.toLowerCase().trim(), cell.getColumnIndex());
            }
        }
        return map;
    }

    private Integer findBulkColumn(Map<String, Integer> columnMap, List<String> candidates) {
        for (String candidate : candidates) {
            Integer idx = columnMap.get(candidate);
            if (idx != null) return idx;
        }
        return null;
    }

    private boolean isBulkRowBlank(Row row) {
        for (Cell cell : row) {
            String value = getBulkCellString(cell);
            if (value != null && !value.isBlank()) return false;
        }
        return true;
    }

    private String getBulkCellString(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield new SimpleDateFormat("yyyy-MM-dd").format(cell.getDateCellValue());
                }
                double d = cell.getNumericCellValue();
                yield (d == Math.floor(d) && !Double.isInfinite(d))
                        ? String.valueOf((long) d)
                        : String.valueOf(d);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try { yield cell.getStringCellValue().trim(); }
                catch (Exception e) {
                    try { yield String.valueOf(cell.getNumericCellValue()); }
                    catch (Exception ex) { yield null; }
                }
            }
            default -> null;
        };
    }

    private Double getBulkCellDecimal(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case NUMERIC -> cell.getNumericCellValue();
            case STRING -> {
                String val = cell.getStringCellValue().replace(",", "").trim();
                if (val.isEmpty() || val.equals("-")) yield null;
                try { yield Double.valueOf(val); }
                catch (Exception e) { yield null; }
            }
            default -> null;
        };
    }

    private Date parseBulkReconDate(Cell cell) {
        if (cell == null) return null;

        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }

        String raw = getBulkCellString(cell);
        if (raw == null || raw.isBlank()) return null;

        List<String> formats = List.of(
                "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "MM/dd/yyyy", "d-MMM-yyyy", "dd-MMM-yyyy", "dd.MM.yyyy"
        );
        for (String fmt : formats) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.ENGLISH);
                sdf.setLenient(false);
                return sdf.parse(raw.trim());
            } catch (ParseException ignored) {}
        }
        return null;
    }

    public GLBalance findByGlMaintenanceIdAndReconDateAndSourceType(Long glId,Date reconDate,SourceType sourceType) {
        log.warn("glbalance request :::glid-->{}  reconDate--> {}  sourceType-->{}", glId, reconDate, sourceType);
        return glBalanceRepository.findByGlMaintenance_IdAndReconDateAndSourceType(
             glId,reconDate,sourceType
        ).orElseThrow(()->new ResourceNotFoundException("GL Balance not found"));
    }

    private String buildSourceConflictMessage(GLBalance balance) {
        if (balance.getSourceType() == SourceType.OTHER) {
            return String.format(
                    "A balance already exists for GL %s with assigned balance name %s",
                    balance.getGlAccount(),
                    balance.getCustomSource()
            );
        }

        return String.format(
                "A balance already exists for GL %s with source type %s",
                balance.getGlAccount(),
                balance.getSourceType()
        );
    }

    private Optional<GLBalance> findExistingForManualSource(GLBalance incoming) {

        if (incoming.getSourceType() == SourceType.OTHER) {

            if (incoming.getBranch() != null) {
                if (incoming.getCurrency() != null) {
                    return glBalanceRepository.findByGlAccountAndSourceTypeAndBranchAndCurrencyAndNormalizedCustomSource(
                            incoming.getGlAccount(), incoming.getSourceType(), incoming.getBranch(), incoming.getCurrency(),
                            normalizeCustomSourceValue(incoming.getCustomSource()), incoming.getFileConfig().getId()).stream().findFirst();
                }
                return glBalanceRepository.findByGlAccountAndSourceTypeAndBranchAndNormalizedCustomSource(incoming.getGlAccount(), incoming.getSourceType(), incoming.getBranch(), normalizeCustomSourceValue(incoming.getCustomSource()), incoming.getFileConfig().getId()).stream().findFirst();
            }

            return glBalanceRepository.findByGlAccountAndSourceTypeAndNormalizedCustomSource(
                            incoming.getGlAccount(),
                            incoming.getSourceType(),
                            normalizeCustomSourceValue(incoming.getCustomSource()), incoming.getFileConfig().getId()
                    )
                    .stream()
                    .findFirst();
        }

        if (incoming.getBranch() != null) {
            if (incoming.getCurrency() != null) {
                return glBalanceRepository.findFirstByGlAccountAndSourceTypeAndBranchAndCurrencyAndFileConfig_Id(
                        incoming.getGlAccount(),
                        incoming.getSourceType(),
                        incoming.getBranch(),
                        incoming.getCurrency(),
                        incoming.getFileConfig().getId()
                );
            }
            return glBalanceRepository.findFirstByGlAccountAndSourceTypeAndBranchAndFileConfig_Id(
                    incoming.getGlAccount(),
                    incoming.getSourceType(),
                    incoming.getBranch(),
                    incoming.getFileConfig().getId()
            );
        }

        return glBalanceRepository.findFirstByGlAccountAndSourceTypeAndFileConfig_Id(
                incoming.getGlAccount(),
                incoming.getSourceType(),
                incoming.getFileConfig().getId()
        );
    }

    private GLBalance updateExistingBalance(GLBalance existing, GLBalance incoming) {
        if (incoming.getOpeningBalance() != null) {
            existing.setOpeningBalance(incoming.getOpeningBalance());
        }
        if (incoming.getClosingBalance() != null) {
            existing.setClosingBalance(incoming.getClosingBalance());
        }

        existing.setGlMaintenance(incoming.getGlMaintenance());
        existing.setModuleType(incoming.getModuleType());
        existing.setCustomSource(incoming.getCustomSource());
        existing.setManuallyInserted(true);
        return glBalanceRepository.save(existing);
    }

    private ModuleSession resolveSession(Long sessionId, GlMaintenance glMaintenance) {
        if (sessionId == null) {
            return null;
        }

        ModuleSession session = moduleSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Module session not found with id: " + sessionId));

        if (!Objects.equals(session.getModuleType().getId(), glMaintenance.getModuleType().getId())) {
            throw new IllegalArgumentException("Selected session does not belong to the GL's module");
        }

        return session;
    }

    private Date parseReconDate(String reconDate) throws ParseException {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        dateFormat.setLenient(false);
        Date parsedDate = dateFormat.parse(reconDate);
        if (!dateFormat.format(parsedDate).equals(reconDate)) {
            throw new InvalidDateFormatException();
        }
        return parsedDate;
    }

    private GLBalance buildBalanceFromRequest(ManualBalanceRequestDTO request) throws ParseException {
        if (request.getOpeningBalance() == null && request.getClosingBalance() == null) {
            throw new IllegalArgumentException("At least one of openingBalance or closingBalance must be provided");
        }

        String customSource = normalizeOptionalText(request.getCustomSource());
        String fileTag = normalizeOptionalText(request.getFileTag());
        if (request.getSourceType() == SourceType.OTHER && customSource == null) {
            throw new IllegalArgumentException("customSource is required when sourceType is OTHER");
        }

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(request.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "GL Maintenance not found with id: " + request.getGlMaintenanceId()));

        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(
                glMaintenance.getId(), request.getSourceType());

        FileConfig fileConfig = matchFileConfig(configs, request.getFileTag());

        Date reconDate = parseReconDate(request.getReconDate());
        ModuleSession session = resolveSession(request.getSessionId(), glMaintenance);

        ReconBranches branch = null;
        if (request.getBranchId() != null) {
            branch = reconBranchesRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Branch not found with id: " + request.getBranchId()));
        }

        Currency currency = null;
        if (request.getCurrencyId() != null) {
            currency = currencyRepository.findById(request.getCurrencyId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Currency not found with id: " + request.getCurrencyId()));
        }

        return GLBalance.builder()
                .glAccount(glMaintenance.getGlNumber())
                .glMaintenance(glMaintenance)
                .moduleType(glMaintenance.getModuleType())
                .sourceType(request.getSourceType())
                .reconDate(reconDate)
                .session(session)
                .branch(branch)
                .currency(currency)
                .customSource(customSource)
                .tag(fileTag)
                .fileConfig(fileConfig)
                .openingBalance(request.getOpeningBalance())
                .closingBalance(request.getClosingBalance())
                .manuallyInserted(true)
                .status(false)
                .approvalStatus(GLBalance.ApprovalStatus.PENDING)
                .requestedBy(getFullNameOrEmail())
                .createdBy(getFullNameOrEmail())
                .build();
    }

    private ManualBalanceResponseDTO toManualBalanceResponse(GLBalance balance) {
        return ManualBalanceResponseDTO.builder()
                .id(balance.getId())
                .glAccount(balance.getGlAccount())
                .glMaintenanceId(balance.getGlMaintenance() != null ? balance.getGlMaintenance().getId() : null)
                .glName(balance.getGlMaintenance() != null ? balance.getGlMaintenance().getGlName() : null)
                .moduleTypeId(balance.getModuleType() != null ? balance.getModuleType().getId() : null)
                .moduleName(balance.getModuleType() != null ? balance.getModuleType().getModuleName() : null)
                .openingBalance(balance.getOpeningBalance())
                .closingBalance(balance.getClosingBalance())
                .sourceType(balance.getSourceType())
                .reconDate(formatReconDate(balance.getReconDate()))
                .sessionId(balance.getSession() != null ? balance.getSession().getId() : null)
                .sessionName(balance.getSession() != null ? balance.getSession().getSessionName() : null)
                .branchId(balance.getBranch() != null ? balance.getBranch().getId() : null)
                .branchName(balance.getBranch() != null ? balance.getBranch().getName() : null)
                .currencyId(balance.getCurrency() != null ? balance.getCurrency().getId() : null)
                .currencyName(balance.getCurrency() != null ? balance.getCurrency().getCurrencyName() : null)
                .customSource(balance.getCustomSource())
                .fileTag(balance.getTag())
                .manuallyInserted(Boolean.TRUE.equals(balance.getManuallyInserted()))
                .status(Boolean.TRUE.equals(balance.getStatus()))
                .approvalStatus(balance.getApprovalStatus())
                .createdBy(balance.getCreatedBy())
                .verifiedBy(balance.getVerifiedBy())
                .reason(balance.getReason())
                .build();
    }

    private String formatReconDate(Date reconDate) {
        if (reconDate == null) {
            return null;
        }
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        return dateFormat.format(reconDate);
    }

    private String normalizeOptionalText(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String normalizeCustomSourceValue(String value) {
        String normalized = normalizeOptionalText(value);
        if (normalized == null) {
            throw new IllegalArgumentException("customSource is required when sourceType is OTHER");
        }
        return normalized;
    }

    private FileConfig matchFileConfig(List<FileConfig> configs, String tag) {
        if (tag == null || configs == null || configs.isEmpty()) {
            return null;
        }

        return configs.stream()
                .filter(fc -> {
                    if (fc.getFileName() == null) {
                        return false;
                    }
                    String cFileName = fc.getFileName().replaceAll("\\{.*?\\}", "").trim();
                    return !cFileName.isEmpty() && tag.contains(cFileName);
                })
                .findFirst()
                .orElse(null);
    }
}
