package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import co.ke.emtechhousee.emtr.Settlements.IMTS.MoneyGram.dto.MoneyGramTransactionRecord;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileCorruptedException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class MoneyGramDailyActivityFileReader {

    // ── Transaction data columns ──────────────────────────────────────────────
    private static final int[] COLS_TRAN_DATE = {1, 2};        // B, C
    private static final int[] COLS_TRAN_ID = {3, 4, 5, 6};  // D, E, F, G
    private static final int[] COLS_TRAN_REF = {7, 8};        // H, I
    private static final int COL_TRAN_TYPE = 10;            // K
    private static final int COL_BASE_AMOUNT = 23;            // X
    private static final int[] COLS_FEE_AMOUNT = {24, 25, 26};  // Y, Z, AA
    private static final int[] COLS_COMM_AMOUNT = {32, 33};      // AG, AH
    private static final int COL_TOTAL_AMOUNT = 35;            // AJ
    // "Account Number" label: B-E (1-4), value: F-N (5-13)
    private static final int[] COLS_ACCT_LABEL = {1, 2, 3, 4};
    private static final int[] COLS_ACCT_VALUE = {5, 6, 7, 8, 9, 10, 11, 12, 13};
    // "Agent Name :" / "Legacy ID :" label: E-H (4-7)
    private static final int[] COLS_CTX_LABEL = {4, 5, 6, 7};
    private static final int[] COLS_BRANCH_VAL = {8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24};
    private static final int[] COLS_LEGACY_VAL = {8, 9, 10};
    // ── Account Total summary row columns (commissions payout block) ─────────
    private static final int COL_ACCT_TOTAL_LABEL = 12; // M — contains "Account Total:"
    private static final int COL_ACCT_TOTAL_TYPE  = 17; // R — "Receive" or "Send"
    private static final int COL_ACCT_NET         = 34; // AI — net USD amount on Account Total rows
    private static final DataFormatter CELL_FORMATTER = new DataFormatter();
    private static final List<String> DATE_FORMATS = List.of(
            "dd/MM/yyyy", "dd-MM-yyyy", "yyyy-MM-dd", "MM/dd/yyyy",
            "d/M/yyyy", "d-M-yyyy", "yyyyMMdd", "dd MMM yyyy",
            "dd MMMM yyyy"
    );
    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final TransactionFilePreview transactionFilePreview;
    private final BranchRepository branchRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;

    public MoneyGramDailyActivityFileReader(FileConfigRepository fileConfigRepository,
                                            SourceLocationRepository sourceLocationRepository,
                                            TransactionFilePreview transactionFilePreview,
                                            BranchRepository branchRepository,
                                            GlMaintenanceRepository glMaintenanceRepository) {
        this.fileConfigRepository = fileConfigRepository;
        this.sourceLocationRepository = sourceLocationRepository;
        this.transactionFilePreview = transactionFilePreview;
        this.branchRepository = branchRepository;
        this.glMaintenanceRepository = glMaintenanceRepository;
    }

    /**
     * Returns a + b treating null as zero; returns null only when both operands are null.
     */
    private static BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return null;
        return (a != null ? a : BigDecimal.ZERO).add(b != null ? b : BigDecimal.ZERO);
    }

    public List<MoneyGramTransactionRecord> readMoneyGramActivityFiles(SourceType sourceType, Long glMaintenanceId, String reconDate) {
        List<MoneyGramTransactionRecord> allRecords = new ArrayList<>();
        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);
        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        // Build legacyCode → branchCode map for the module so transaction records carry the branch code.
        Long moduleTypeId = glMaintenanceRepository.findById(glMaintenanceId)
                .map(GlMaintenance::getModuleType)
                .map(mt -> mt.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "GL Maintenance not found: " + glMaintenanceId));

        List<Branch> branches = branchRepository.findAllByTypeAndModuleType_Id(BranchType.BRANCH, moduleTypeId);
        Map<String, String> accntBranchesMap = branches.stream()
                .filter(b -> b.getLegacyCode() != null && b.getBranchCode() != null)
                .collect(Collectors.toMap(
                        b -> b.getLegacyCode().trim().toUpperCase(),
                        b -> b.getBranchCode().trim().toUpperCase(),
                        (existing, duplicate) -> existing
                ));

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            sourceType + " file configuration not found"));

            String localPath = sourceLocation.getLocalPath();

            // Resolve path with placeholders if they exist
            if (localPath.contains("{")) {
                localPath = transactionFilePreview.resolvePath(localPath, reconDate, null);
                log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
            }

            File fileDir = new File(localPath);
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
            }

            List<File> reconFiles;

            switch (reconFileConfig.getFileExtension().toLowerCase()) {
                case ".txt", ".csv", ".xml", ".xls", ".xlsx" -> {
                    reconFiles = transactionFilePreview.listMatchingFiles(fileDir, reconFileConfig, reconDate, null);
                }
                default -> throw new FileReaderException(
                        "Unsupported file extension: " + reconFileConfig.getFileExtension());
            }

            if (reconFiles.isEmpty()) {
                String resolvedFileName = transactionFilePreview.resolveFileName(reconFileConfig.getFileName(), reconDate, null);
                String dateStr = transactionFilePreview.formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                log.warn("No reconciliation file found. Pattern: '{}', Resolved: '{}', Date: '{}', Extension: '{}'",
                        reconFileConfig.getFileName(), resolvedFileName, dateStr, reconFileConfig.getFileExtension());
                throw new FileNotFoundException(String.format(
                        "No reconciliation file found for prefix %s, date %s, and extension %s",
                        resolvedFileName, dateStr, reconFileConfig.getFileExtension()));
            }

            for (File reconFile : reconFiles) {
                List<MoneyGramTransactionRecord> batch = processXLSXActivityFile(reconFile, accntBranchesMap, reconDate);
                allRecords.addAll(batch);
            }
        }
        return allRecords;
    }

    List<MoneyGramTransactionRecord> processXLSXActivityFile(File file, Map<String, String> accntBranchesMap, String reconDate) {

        if (file == null || !file.exists()) {
            throw new FileNotFoundException(
                    "File not found: " + (file != null ? file.getAbsolutePath() : "null"));
        }
        if (!file.canRead()) {
            throw new FileReaderException("File is not readable: " + file.getAbsolutePath());
        }


        IOUtils.setByteArrayMaxOverride(1_073_741_824);

        try (Workbook workbook = WorkbookFactory.create(new FileInputStream(file))) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new FileReaderException(
                        "Excel workbook '" + file.getName() + "' is empty or contains no sheets.");
            }

            int lastRow = sheet.getLastRowNum();
            List<BlockInfo> blocks = discoverBlocks(sheet, file.getName());
            if (blocks.isEmpty()) {
                throw new FileReaderException(
                        "'" + file.getName() + "': no Settlement Id / Business Date block found.");
            }

            List<MoneyGramTransactionRecord> allRecords = new ArrayList<>();

            if (blocks.size() == 1) {
                // ── Regular daily file — single block ───────────────────────
                BlockInfo b = blocks.get(0);
                validateDailyBlockDate(b.rawBusinessDate(), reconDate, file.getName());
                log.info("'{}': single block (daily). Data starts at row {}.", file.getName(), b.dataStart() + 1);
                allRecords.addAll(readDailyBlock(sheet, b.dataStart(), lastRow, accntBranchesMap, file.getName()));
            } else {
                // ── End-of-month file — block 0 = commissions, block 1 = daily ──
                BlockInfo commBlock  = blocks.get(0);
                BlockInfo dailyBlock = blocks.get(1);

                if (!commBlock.isDateRange()) {
                    log.warn("'{}': first block Business Date '{}' is not a date range — expected commissions block.",
                            file.getName(), commBlock.rawBusinessDate());
                }
                validateDailyBlockDate(dailyBlock.rawBusinessDate(), reconDate, file.getName());

                int commEndRow  = dailyBlock.settlementIdRow() - 1;
                int dailyEndRow = lastRow;

                log.info("'{}': two blocks — commissions rows {}-{}, daily rows {}-{}.",
                        file.getName(),
                        commBlock.dataStart() + 1, commEndRow + 1,
                        dailyBlock.dataStart() + 1, dailyEndRow + 1);

                allRecords.addAll(readCommissionsBlock(sheet, commBlock.dataStart(), commEndRow,
                        accntBranchesMap, reconDate, file.getName()));
                allRecords.addAll(readDailyBlock(sheet, dailyBlock.dataStart(), dailyEndRow,
                        accntBranchesMap, file.getName()));
            }

            return allRecords;

        } catch (FileNotFoundException | FileReaderException | FileCorruptedException e) {
            throw e;
        } catch (IOException e) {
            throw new FileReaderException(
                    "Cannot open file '" + file.getName() + "': " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error reading '{}'", file.getName(), e);
            throw new FileReaderException(
                    "Failed to process '" + file.getName() + "': " + e.getMessage());
        }
    }

    private MoneyGramTransactionRecord extractIMTRecord(
            Row row, int rowIdx,
            String tranRef, String tranType,
            String accountNumber, String branchName, String legacyId,
            Map<String, String> accntBranchesMap) {

        Date tranDate = readDateCell(row, rowIdx, COLS_TRAN_DATE);
        String tranId = readFirstNonBlank(row, COLS_TRAN_ID);

        // Map internal type codes to ledger-side indicators
        String mappedTranType = switch (tranType.trim().toUpperCase()) {
            case "SEN" -> "D";   // Debit  / Send
            case "REC" -> "C";   // Credit / Receive
            case "REF" -> "C";   // Credit / Refund (treated same as Receive)
            default -> tranType;
        };

        // SEN transactions: base amount is taken from col AJ (the total send amount).
        // REC transactions: base amount is taken from col X.
        // REF transactions: base amount is taken from col AJ (same as SEN).
        String trimmedType = tranType.trim().toUpperCase();
        BigDecimal baseAmount = ("SEN".equals(trimmedType) || "REF".equals(trimmedType))
                ? parseAmount(row, rowIdx, "baseAmount", COL_TOTAL_AMOUNT)
                : parseAmount(row, rowIdx, "baseAmount", COL_BASE_AMOUNT);
        BigDecimal feeAmount = parseAmount(row, rowIdx, "feeAmount", COLS_FEE_AMOUNT);
        BigDecimal commAmount = parseAmount(row, rowIdx, "commAmount", COLS_COMM_AMOUNT);

        // Resolve branch code from the section-level legacy ID using the branches map.
        String branchCode = (legacyId != null)
                ? accntBranchesMap.get(legacyId.trim().toUpperCase())
                : null;
        if (branchCode == null) {
            log.warn("Row {}: legacyId '{}' not matched to any branch legacy code [tranRef={}]",
                    rowIdx + 1, legacyId, tranRef);
        }

        return MoneyGramTransactionRecord.builder()
                .tranDate(tranDate)
                .tranId(tranId)
                .tranRef(tranRef)
                .legacyid(legacyId)
                .branchName(branchName)
                .branchCode(branchCode)
                .accountNumber(accountNumber)
                .tranType(mappedTranType)
                .baseAmount(baseAmount)
                .feeAmount(feeAmount)
                .commAmount(commAmount)
                .build();
    }

    /**
     * Reads individual daily transaction rows from [{@code startRow}, {@code endRow}].
     * Applies the same section-header detection and tranRef/tranType guards as before,
     * then deduplicates by tranRef (summing commAmount for duplicate SEN rows).
     */
    private List<MoneyGramTransactionRecord> readDailyBlock(
            Sheet sheet, int startRow, int endRow,
            Map<String, String> accntBranchesMap, String fileName) {

        List<MoneyGramTransactionRecord> records = new ArrayList<>();

        String currentAccountNumber = null;
        String currentBranchName    = null;
        String currentLegacyId      = null;

        for (int rowIdx = startRow; rowIdx <= endRow; rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            if (row == null) continue;

            // ── Section-header rows — update context ─────────────────────────────
            String acctLabel = readFirstNonBlank(row, COLS_ACCT_LABEL);
            if (acctLabel != null && acctLabel.toLowerCase().contains("account number")) {
                currentAccountNumber = readFirstNonBlank(row, COLS_ACCT_VALUE);
                currentBranchName    = null;
                currentLegacyId      = null;
                log.debug("Row {}: account-number section → '{}'", rowIdx + 1, currentAccountNumber);
                continue;
            }

            String ctxLabel = readFirstNonBlank(row, COLS_CTX_LABEL);
            if (ctxLabel != null) {
                String ctxLower = ctxLabel.toLowerCase();
                if (ctxLower.contains("agent name")) {
                    currentBranchName = readFirstNonBlank(row, COLS_BRANCH_VAL);
                    log.debug("Row {}: branch-name → '{}'", rowIdx + 1, currentBranchName);
                    continue;
                }
                if (ctxLower.contains("legacy id")) {
                    currentLegacyId = readFirstNonBlank(row, COLS_LEGACY_VAL);
                    log.debug("Row {}: legacy-id → '{}'", rowIdx + 1, currentLegacyId);
                    continue;
                }
            }

            // ── Guard: tranRef (H, I) must be present ────────────────────────────
            String tranRef = readFirstNonBlank(row, COLS_TRAN_REF);
            if (tranRef == null || tranRef.isBlank()) {
                log.debug("Row {}: skipped – tranRef blank", rowIdx + 1);
                continue;
            }

            // tranType (col K) distinguishes real transactions from metadata rows
            String tranType = readCell(row, COL_TRAN_TYPE);
            if (tranType == null || tranType.isBlank()) {
                log.debug("Row {}: skipped – tranType blank [tranRef={}]", rowIdx + 1, tranRef);
                continue;
            }

            try {
                records.add(extractIMTRecord(row, rowIdx, tranRef, tranType,
                        currentAccountNumber, currentBranchName, currentLegacyId, accntBranchesMap));
            } catch (FileCorruptedException e) {
                throw e;
            } catch (FileReaderException e) {
                throw new FileReaderException("Row " + (rowIdx + 1) + ": " + e.getMessage());
            }
        }

        // ── Deduplicate by tranRef ────────────────────────────────────────────────
        // Typically occurs for SEN transactions where a second row carries excise duty only.
        LinkedHashMap<String, MoneyGramTransactionRecord> mergedMap = new LinkedHashMap<>();
        for (MoneyGramTransactionRecord r : records) {
            MoneyGramTransactionRecord existing = mergedMap.get(r.getTranRef());
            if (existing != null) {
                log.debug("Merging duplicate tranRef '{}' — accumulating commAmount only", r.getTranRef());
                mergedMap.put(r.getTranRef(), MoneyGramTransactionRecord.builder()
                        .tranDate(existing.getTranDate())
                        .tranId(existing.getTranId())
                        .tranRef(existing.getTranRef())
                        .legacyid(existing.getLegacyid())
                        .branchName(existing.getBranchName())
                        .branchCode(existing.getBranchCode())
                        .accountNumber(existing.getAccountNumber())
                        .tranType(existing.getTranType())
                        .baseAmount(existing.getBaseAmount())
                        .feeAmount(existing.getFeeAmount())
                        .commAmount(safeAdd(existing.getCommAmount(), r.getCommAmount()))
                        .build());
            } else {
                mergedMap.put(r.getTranRef(), r);
            }
        }

        List<MoneyGramTransactionRecord> deduped = new ArrayList<>(mergedMap.values());
        log.info("'{}': daily block rows {}-{} → {} raw record(s), {} after dedup.",
                fileName, startRow + 1, endRow + 1, records.size(), deduped.size());
        return deduped;
    }

    /**
     * Reads the end-of-month commissions payout block.  Instead of individual transactions
     * it reads only the <em>Account Total</em> summary rows (col M contains "Account Total:",
     * col R contains "Receive" or "Send") and extracts the net USD amount from col AI.
     * Each resulting record has {@link MoneyGramTransactionRecord#isCommissionPayout()} = true.
     */
    private List<MoneyGramTransactionRecord> readCommissionsBlock(
            Sheet sheet, int startRow, int endRow,
            Map<String, String> accntBranchesMap,
            String reconDate, String fileName) {

        List<MoneyGramTransactionRecord> records = new ArrayList<>();
        Date reconDateAsDate = java.sql.Date.valueOf(parseReconDate(reconDate, fileName));

        String currentAccountNumber = null;
        String currentBranchName    = null;
        String currentLegacyId      = null;

        for (int rowIdx = startRow; rowIdx <= endRow; rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            if (row == null) continue;

            // ── Section-header rows — same detection as daily block ───────────────
            String acctLabel = readFirstNonBlank(row, COLS_ACCT_LABEL);
            if (acctLabel != null && acctLabel.toLowerCase().contains("account number")) {
                currentAccountNumber = readFirstNonBlank(row, COLS_ACCT_VALUE);
                currentBranchName    = null;
                currentLegacyId      = null;
                log.debug("Row {}: [comm] account-number section → '{}'", rowIdx + 1, currentAccountNumber);
                continue;
            }

            String ctxLabel = readFirstNonBlank(row, COLS_CTX_LABEL);
            if (ctxLabel != null) {
                String ctxLower = ctxLabel.toLowerCase();
                if (ctxLower.contains("agent name")) {
                    currentBranchName = readFirstNonBlank(row, COLS_BRANCH_VAL);
                    log.debug("Row {}: [comm] branch-name → '{}'", rowIdx + 1, currentBranchName);
                    continue;
                }
                if (ctxLower.contains("legacy id")) {
                    currentLegacyId = readFirstNonBlank(row, COLS_LEGACY_VAL);
                    log.debug("Row {}: [comm] legacy-id → '{}'", rowIdx + 1, currentLegacyId);
                    continue;
                }
            }

            // ── Detect Account Total summary rows ─────────────────────────────────
            // These have "Account Total:" in col M (index 12) and "Receive"/"Send"/"Refund"
            // in col R (index 17).  The KES amount is on the NEXT row in col AI.
            String acctTotalLabel = readCell(row, COL_ACCT_TOTAL_LABEL);
            if (acctTotalLabel != null && acctTotalLabel.toLowerCase().contains("account total")) {
                String acctTotalType = readCell(row, COL_ACCT_TOTAL_TYPE);
                if (acctTotalType != null && !acctTotalType.isBlank()) {
                    Row amountRow = sheet.getRow(rowIdx + 1);
                    BigDecimal netAmount = (amountRow != null)
                            ? parseAmount(amountRow, rowIdx + 1, "commNetAmount", COL_ACCT_NET)
                            : null;
                    if (netAmount == null) {
                        log.debug("Row {}: [comm] Account Total row — no KES amount on next row in col AI — skipped.", rowIdx + 1);
                    } else {
                        String branchCode = (currentLegacyId != null)
                                ? accntBranchesMap.get(currentLegacyId.trim().toUpperCase())
                                : null;
                        if (branchCode == null) {
                            log.warn("Row {}: [comm] legacyId '{}' not matched to any branch legacy code [branchName={}]",
                                    rowIdx + 1, currentLegacyId, currentBranchName);
                        }
                        records.add(MoneyGramTransactionRecord.builder()
                                .tranDate(reconDateAsDate)
                                .legacyid(currentLegacyId)
                                .branchName(currentBranchName)
                                .branchCode(branchCode)
                                .accountNumber(currentAccountNumber)
                                // Sign rule: negative file amount = Credit, positive = Debit
                                .tranType(netAmount.compareTo(BigDecimal.ZERO) < 0 ? "C" : "D")
                                .baseAmount(netAmount)
                                .commissionPayout(true)
                                .build());
                        log.debug("Row {}: [comm] payout → branch='{}' type='{}' net={}",
                                rowIdx + 1, currentBranchName,
                                netAmount.compareTo(BigDecimal.ZERO) < 0 ? "C" : "D", netAmount);
                    }
                }
                continue;
            }

            // ── Detect Summary Total row (col J = "Total :", col T = "trn") ─────────
            // The Summary Information section near the end of the commissions block has a
            // "Total : trn" row whose AI value is the KES grand total of all payouts.
            // This is stored as a single offsetting debit entry (tranType="D").
            String summaryLabel = readCell(row, 9); // col J
            if (summaryLabel != null && summaryLabel.toLowerCase().contains("total")
                    && !summaryLabel.toLowerCase().contains("grand")) {
                String rowType = readCell(row, 19); // col T — "trn" or "stl"
                if ("trn".equalsIgnoreCase(rowType != null ? rowType.trim() : "")) {
                    BigDecimal totalAmount = parseAmount(row, rowIdx, "commSummaryTotal", COL_ACCT_NET);
                    if (totalAmount != null) {
                        records.add(MoneyGramTransactionRecord.builder()
                                .tranDate(reconDateAsDate)
                                .tranType("D")
                                .baseAmount(totalAmount)
                                .commissionPayout(true)
                                .build());
                        log.debug("Row {}: [comm] summary Total (trn) → {}", rowIdx + 1, totalAmount);
                    }
                }
            }
        }

        log.info("'{}': extracted {} commission payout record(s) from commissions block.", fileName, records.size());
        return records;
    }

    /** Holds the location and Business Date string for one Settlement Id / Business Date block. */
    private record BlockInfo(int settlementIdRow, String rawBusinessDate, int dataStart) {
        /** {@code true} when the Business Date is a month range (e.g. "04/01/2026 to 04/30/2026"). */
        boolean isDateRange() { return rawBusinessDate.contains(" to "); }
    }

    /**
     * Scans the entire sheet for all "Settlement Id:" / "Business Date:" header pairs
     * and returns one {@link BlockInfo} per pair found.  A normal daily file has one block;
     * an end-of-month file has two blocks (commissions first, daily second).
     */
    private List<BlockInfo> discoverBlocks(Sheet sheet, String fileName) {
        List<BlockInfo> blocks = new ArrayList<>();
        int lastRow = sheet.getLastRowNum();

        for (int rowIdx = 0; rowIdx <= lastRow; rowIdx++) {
            Row row = sheet.getRow(rowIdx);
            if (row == null) continue;

            String rowText = rowText(row);
            if (!rowText.toLowerCase().contains("settlement id:")) continue;

            // ── Found "Settlement Id:" — next row must contain "Business Date:" ──
            if (rowIdx + 1 > lastRow)
                throw new FileReaderException(
                        "'" + fileName + "': 'Settlement Id:' at row " + (rowIdx + 1) +
                        " but file has no following row.");

            Row nextRow = sheet.getRow(rowIdx + 1);
            String nextText = nextRow != null ? rowText(nextRow) : "";
            if (!nextText.toLowerCase().contains("business date:"))
                throw new FileReaderException(
                        "'" + fileName + "': expected 'Business Date:' immediately after 'Settlement Id:'" +
                        " (row " + (rowIdx + 1) + ") but got: \"" + nextText + "\".");

            // Extract Business Date from the specific cell that contains the label,
            // not from the full concatenated row text (other cells on the same row such
            // as "Payment Due Date : ..." would otherwise corrupt the value).
            String rawDate = null;
            if (nextRow != null) {
                for (int col = 1; col <= 35; col++) {
                    String cellVal = readCell(nextRow, col);
                    if (cellVal != null && cellVal.toLowerCase().contains("business date:")) {
                        rawDate = extractAfterLabel(cellVal, "business date:").trim();
                        break;
                    }
                }
            }
            if (rawDate == null || rawDate.isBlank())
                throw new FileReaderException(
                        "'" + fileName + "': 'Business Date:' at row " + (rowIdx + 2) +
                        " has an empty value.");

            // Settlement Id  → rowIdx
            // Business Date  → rowIdx + 1
            // skip row 1     → rowIdx + 2
            // skip row 2     → rowIdx + 3
            // skip row 3     → rowIdx + 4
            // data starts    → rowIdx + 5
            int dataStart = rowIdx + 5;
            blocks.add(new BlockInfo(rowIdx, rawDate, dataStart));
            log.debug("'{}': block at rows {}-{}; Business Date='{}'; data starts row {}.",
                    fileName, rowIdx + 1, rowIdx + 2, rawDate, dataStart + 1);

            // Skip ahead past the header rows so the next scan picks up the correct
            // Settlement Id for any second block.
            rowIdx = dataStart - 1;
        }

        return blocks;
    }

    /**
     * Validates that {@code rawBusinessDate} (format {@code MM/dd/yyyy}) equals the
     * parsed {@code reconDate}.  Throws {@link FileReaderException} on mismatch.
     */
    private void validateDailyBlockDate(String rawBusinessDate, String reconDate, String fileName) {
        LocalDate targetDate = parseReconDate(reconDate, fileName);
        LocalDate fileDate;
        try {
            fileDate = LocalDate.parse(rawBusinessDate.trim(), DateTimeFormatter.ofPattern("MM/dd/yyyy"));
        } catch (DateTimeParseException e) {
            throw new FileReaderException(
                    "'" + fileName + "': cannot parse Business Date '" + rawBusinessDate +
                    "'. Expected format MM/dd/yyyy.");
        }
        if (!fileDate.equals(targetDate)) {
            throw new FileReaderException(String.format(
                    "'%s': Business Date in file (%s) does not match recon date (%s).",
                    fileName, rawBusinessDate.trim(), reconDate));
        }
    }

    /** Concatenates all non-blank cell values in columns B–AJ (0-based 1–35) of a row. */
    private String rowText(Row row) {
        StringBuilder sb = new StringBuilder();
        for (int col = 1; col <= 35; col++) {
            String val = readCell(row, col);
            if (val != null && !val.isBlank()) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(val.trim());
            }
        }
        return sb.toString();
    }

    /** Returns the substring in {@code text} that follows {@code label} (case-insensitive). */
    private String extractAfterLabel(String text, String label) {
        int idx = text.toLowerCase().indexOf(label);
        return idx < 0 ? "" : text.substring(idx + label.length());
    }

    /** Parses the {@code reconDate} string to a {@link LocalDate} using common formats. */
    private LocalDate parseReconDate(String reconDate, String fileName) {
        List<DateTimeFormatter> formatters = List.of(
                DateTimeFormatter.ofPattern("yyyy-MM-dd"),
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("MM/dd/yyyy"),
                DateTimeFormatter.ofPattern("dd-MM-yyyy"),
                DateTimeFormatter.ofPattern("yyyyMMdd")
        );
        for (DateTimeFormatter fmt : formatters) {
            try {
                return LocalDate.parse(reconDate.trim(), fmt);
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new FileReaderException(
                "'" + fileName + "': cannot parse recon date '" + reconDate + "' — unsupported format.");
    }

    private String readFirstNonBlank(Row row, int... cols) {
        for (int col : cols) {
            String value = readCell(row, col);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private String readCell(Row row, int col) {
        if (row == null || col < 0) return null;
        Cell cell = row.getCell(col);
        if (cell == null) return null;

        CellType type = cell.getCellType() == CellType.FORMULA
                ? cell.getCachedFormulaResultType()
                : cell.getCellType();
        if (type == CellType.BLANK) return null;

        String value = CELL_FORMATTER.formatCellValue(cell).trim();
        return value.isBlank() ? null : value;
    }

    private Date readDateCell(Row row, int rowIdx, int... cols) {
        for (int col : cols) {
            if (row == null || col < 0) continue;
            Cell cell = row.getCell(col);
            if (cell == null) continue;

            CellType type = cell.getCellType() == CellType.FORMULA
                    ? cell.getCachedFormulaResultType()
                    : cell.getCellType();
            if (type == CellType.BLANK) continue;

            // Native Excel date – read local date to avoid timezone/locale day-month swap
            if (type == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return java.sql.Date.valueOf(cell.getLocalDateTimeCellValue().toLocalDate());
            }

            String raw = CELL_FORMATTER.formatCellValue(cell).trim();
            if (!raw.isBlank()) {
                return parseDate(raw, rowIdx, "tranDate");
            }
        }
        return null;
    }

    private BigDecimal parseAmount(Row row, int rowIdx, String fieldName, int... cols) {
        String raw = readFirstNonBlank(row, cols);
        if (raw == null || raw.isBlank()) {
            return null;
        }

        String trimmed = raw.trim();

        // Detect negative in all common formats: (leading minus: -1,234.56, trailing minus: 1,234.56- (some accounting exports),
        // parenthetical negative: (1,234.56)   (standard accounting / Excel format)
        boolean negative = trimmed.startsWith("-") || trimmed.endsWith("-") || (trimmed.startsWith("(") && trimmed.endsWith(")"));

        // Strip everything except digits and the decimal point
        String digitsOnly = trimmed.replaceAll("[,\\s]", "").replaceAll("[^0-9.]", "").trim();

        if (digitsOnly.isBlank()) {
            throw new FileCorruptedException(
                    "File corrupted: field '" + fieldName + "' at row " + (rowIdx + 1) +
                    " contains a non-numeric value '" + raw + "'. Expected a numeric amount.");
        }

        try {
            BigDecimal value = new BigDecimal(digitsOnly);
            return negative ? value.negate() : value;
        } catch (NumberFormatException e) {
            throw new FileCorruptedException(
                    "File corrupted: cannot parse '" + raw + "' as a number for field '" +
                    fieldName + "' at row " + (rowIdx + 1) + ".");
        }
    }

    private Date parseDate(String raw, int rowIdx, String fieldName) {
        String value = raw.trim();
        for (String fmt : DATE_FORMATS) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.ENGLISH);
                sdf.setLenient(false);
                return sdf.parse(value);
            } catch (ParseException ignored) {
                // try next format
            }
        }
        throw new FileReaderException(
                "Invalid date value '" + value + "' for field '" + fieldName +
                "' at row " + (rowIdx + 1) +
                ". Accepted formats: dd/MM/yyyy, yyyy-MM-dd, dd-MM-yyyy, dd MMM yyyy, yyyyMMdd.");
    }

}
