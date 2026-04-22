package co.ke.emtechhousee.emtr.Settlements.pesalink.processors;

import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.models.RatesConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository.RatesConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.Fees;
import co.ke.emtechhousee.emtr.Utils.CodeUtils;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenance;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenanceRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges.RmRanges;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ParticipantResponse;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewSummary;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Component("PESALINK")
@RequiredArgsConstructor
public class PesalinkSettlementProcessor implements PostingFileGenerator {

    private final TransactionFilePreview    transactionFilePreview;
    private final RateMaintenanceRepository rateMaintenanceRepository;
    private final RatesConfigRepository     ratesConfigRepository;
    private final SettlementRepository      settlementRepository;
    private final ModuleSessionRepository   moduleSessionRepository;
    private final BranchRepository          branchRepository;

    private static final DateTimeFormatter INPUT_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter OUTPUT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("MMM");
    private static final String[] EXCEL_HEADERS = {
            "SOURCE_CODE", "BATCH_NO", "BRANCH_CODE", "CURR_NO", "UPLOAD_STAT",
            "FIN_CYCLE", "PERIOD_CODE", "CCY_CD", "INITIATION_DATE", "AMOUNT",
            "LCY_EQUIVALENT", "EXCH_RATE", "ACCOUNT", "ACCOUNT_BRANCH", "TXN_CODE",
            "DR_CR", "VALUE_DATE", "ADDL_TEXT", "INSTRUMENT_NO"
    };
    private static final String PRIMARY_PIC = "70";

    private final Map<String, Set<Integer>> usedBatchNumbers = new HashMap<>();

    @Transactional
    public void settlePesalink(SettlementProcessRequest request, ModuleType moduleType) {

        String settlementDate = request.getSettlementDate();
        Long   sessionId      = request.getSessionId();
        Date   parsedDate     = parseSettlementDate(settlementDate);

        if (settlementRepository.existsByModuleType_IdAndSession_IdAndSettlementDate(
                moduleType.getId(), sessionId, parsedDate)) {
            throw new ResourceValidationException(
                    "Settlement records for this session and date have already been submitted.");
        }

        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, sessionId, settlementDate, rawRecords);

        if (rawRecords.isEmpty()) {
            throw new ResourceValidationException(
                    "No settlement records found to save for date: " + settlementDate);
        }

        validateDebitOriginators(rawRecords, moduleType);

        ModuleSession     session  = resolveSession(sessionId);
        GlMaintenance     gl       = moduleType.getGlMaintenances().getFirst();
        List<Settlements> entities = settlementsMapper(rawRecords, parsedDate, moduleType, gl, session);

        settlementRepository.saveAll(entities);

        log.info("Saved {} Pesalink settlement records — module: {}, session: {}, date: {}",
                entities.size(), moduleType.getModuleName(), sessionId, settlementDate);
    }



    public List<ParticipantResponse> review(Long moduleTypeId, Long sessionId,
                                            String settlementDate, ModuleType moduleType) {
        moduleSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session not found"));
        Date parsedDate = parseSettlementDate(settlementDate);

        List<Settlements> allEntities =
                settlementRepository.findAllForSession(moduleTypeId, sessionId, parsedDate);

        if (allEntities.isEmpty()) {
            throw new ResourceValidationException(
                    "No saved records found. Please save settlement first.");
        }

        List<TransactionRecord> allCharges = new ArrayList<>();
        getFeesReport(moduleType, sessionId, settlementDate, allCharges);
        List<Fees> feesReport = feesMapper(allCharges);

        ModuleSession session = resolveSession(sessionId);
        return buildParticipantResponses(allEntities, settlementDate, moduleType, session, feesReport);
    }



    public List<ParticipantResponse> previewReview(SettlementProcessRequest request,
                                                   ModuleType moduleType) {
        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, request.getSessionId(),
                request.getSettlementDate(), rawRecords);

        if (rawRecords.isEmpty()) {
            throw new ResourceValidationException(
                    "No settlement records found in file for date: " + request.getSettlementDate());
        }

        validateDebitOriginators(rawRecords, moduleType);

        Date          parsedDate = parseSettlementDate(request.getSettlementDate());
        ModuleSession session    = resolveSession(request.getSessionId());
        GlMaintenance gl         = moduleType.getGlMaintenances().getFirst();
        String        currency   = gl.getCurrency().getCurrencyName();

        List<Settlements> shells = rawRecords.stream()
                .filter(Objects::nonNull)
                .map(txn -> Settlements.builder()
                        .transactionType(txn.getTranType())
                        .gl_account(gl.getGlNumber())
                        .cardNumber(txn.getCardNumber())
                        .settlementDate(parsedDate)
                        .referenceNumber(txn.getRrn())
                        .settlementAmount(txn.getTranAmount())
                        .subsidiary(moduleType.getSubsidiary().getSubsidiaryName())
                        .senderAccount(txn.getColumnF())
                        .receiverAccount(txn.getColumnG())
                        .originatorPic(txn.getColumnH())
                        .receiverPic(txn.getColumnI())
                        .currency(currency)
                        .valueDate(Optional.ofNullable(txn.getColumnR())
                                .map(ldt -> Date.from(ldt.atZone(ZoneId.of("Africa/Nairobi")).toInstant()))
                                .orElse(null))
                        .partTranType(txn.getTranType())
                        .transParticular(txn.getTranParticular())
                        .terminalNumber(txn.getChannel())
                        .glMaintenance(gl)
                        .moduleType(moduleType)
                        .session(session)
                        .build())
                .toList();

        List<TransactionRecord> allCharges = new ArrayList<>();
        getFeesReport(moduleType, request.getSessionId(), request.getSettlementDate(), allCharges);
        List<Fees> feesReport = feesMapper(allCharges);

        return buildParticipantResponses(shells, request.getSettlementDate(), moduleType, session, feesReport);
    }


    private List<ParticipantResponse> buildParticipantResponses(List<Settlements> entities,
                                                                String settlementDate,
                                                                ModuleType moduleType,
                                                                ModuleSession session,
                                                                List<Fees> feesReport) {
        String finCycle      = deriveFinCycle(settlementDate);
        String periodCode    = derivePeriodCode(settlementDate);
        String initDate      = formatInitiationDate(settlementDate);
        String narrationDate = LocalDate.parse(settlementDate, INPUT_FMT)
                .format(DateTimeFormatter.ofPattern("dd-MM-yyyy"));
        String vatDatePart   = LocalDate.parse(settlementDate, INPUT_FMT)
                .format(DateTimeFormatter.ofPattern("ddMMyyyy"));
        String currency      = moduleType.getGlMaintenances().getFirst().getCurrency().getCurrencyName();
        String sessionName   = session.getSessionName();

        Branch pic70Branch = resolveParticipantBranch(PRIMARY_PIC, moduleType);

        Optional<RatesConfig> vatConfigOpt = ratesConfigRepository
                .findActiveByModuleTypeAndRateType(moduleType.getId(), RateType.SETTLEMENT);

        Map<String, Branch>             picBranchMap   = new LinkedHashMap<>();
        Map<String, List<Settlements>>  picEntitiesMap = new LinkedHashMap<>();

        for (Settlements s : entities) {
            String pic;
            Branch branch;

            if ("D".equalsIgnoreCase(s.getTransactionType())) {
                branch = resolveParticipantBranch(s.getOriginatorPic(), moduleType);
                pic    = branch.getBranchCode();
            } else {
                Optional<Branch> receiverOpt = tryResolveParticipantBranch(s.getReceiverPic(), moduleType);
                branch = receiverOpt.orElse(pic70Branch);
                pic    = branch.getBranchCode();
            }

            picBranchMap.putIfAbsent(pic, branch);
            picEntitiesMap.computeIfAbsent(pic, k -> new ArrayList<>()).add(s);
        }

        Map<String, Fees> feesReportMap = new HashMap<>();
        if (feesReport != null) {
            for (Fees f : feesReport) {
                if (f.getPic() != null) {
                    feesReportMap.put(CodeUtils.stripLeadingZeros(f.getPic()), f);
                }
            }
        }

        List<ParticipantResponse> responses = new ArrayList<>();

        for (Map.Entry<String, List<Settlements>> entry : picEntitiesMap.entrySet()) {
            String            pic      = entry.getKey();
            Branch            branch   = picBranchMap.get(pic);
            List<Settlements> picList  = entry.getValue();

            String glAccount = branch.getSettlementAccount();

            List<Settlements> debits  = picList.stream()
                    .filter(s -> "D".equalsIgnoreCase(s.getTransactionType()))
                    .toList();
            List<Settlements> credits = picList.stream()
                    .filter(s -> "C".equalsIgnoreCase(s.getTransactionType()))
                    .toList();

            List<ReviewRow> rows  = new ArrayList<>();
            int             rowNo = 1;

            BigDecimal totalDebitAmount = BigDecimal.ZERO;
            for (Settlements s : debits) {
                BigDecimal amt = scaled(s.getSettlementAmount());
                totalDebitAmount = totalDebitAmount.add(amt);
                String narration = formatNarration(null, narrationDate,
                        s.getSenderAccount(), s.getReceiverAccount(), s.getReferenceNumber());
                rows.add(buildRow(s, amt, rowNo++, finCycle, periodCode,
                        initDate, currency, narration, glAccount, s.getReferenceNumber()));
            }

            BigDecimal totalChargeAmount = BigDecimal.ZERO;
            for (Settlements s : debits) {
                BigDecimal txnAmt    = scaled(s.getSettlementAmount());
                BigDecimal chargeAmt = calculateChargeAmountByBranch(txnAmt, branch, moduleType);
                totalChargeAmount = totalChargeAmount.add(chargeAmt);
            }

            Fees       reportFee        = feesReportMap.get(CodeUtils.stripLeadingZeros(pic));
            BigDecimal reportedFeeAmount = reportFee != null ? reportFee.getFeeAmount() : null;
            String     warning          = null;
            boolean    useReportedFee   = false;

            if (reportedFeeAmount != null) {
                BigDecimal difference = totalChargeAmount.subtract(reportedFeeAmount).abs();
                if (difference.compareTo(BigDecimal.valueOf(0.01)) > 0) {
                    warning = "The feesreport does not reflect what the system got after calculating "
                            + "the charges. (Calculated: " + totalChargeAmount
                            + ", Reported: " + reportedFeeAmount + ")";
                    if (!PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(pic))) {
                        useReportedFee    = true;
                        totalChargeAmount = reportedFeeAmount;
                    }
                }
            } else {
                warning = "No fee report entry found for PIC " + pic;
            }

            if (useReportedFee) {
                if (!debits.isEmpty()) {
                    Settlements s        = debits.getFirst();
                    String      narration = "Charges for PIC " + pic;
                    rows.add(buildRow(s, totalChargeAmount, rowNo++, finCycle, periodCode,
                            initDate, currency, narration, glAccount, s.getReferenceNumber()));
                }
            } else {
                for (Settlements s : debits) {
                    BigDecimal txnAmt    = scaled(s.getSettlementAmount());
                    BigDecimal chargeAmt = calculateChargeAmountByBranch(txnAmt, branch, moduleType);
                    String     narration = formatNarration("Charges", narrationDate,
                            s.getSenderAccount(), s.getReceiverAccount(), s.getReferenceNumber());
                    rows.add(buildRow(s, chargeAmt, rowNo++, finCycle, periodCode,
                            initDate, currency, narration, glAccount, s.getReferenceNumber()));
                }
            }

            boolean    vatApplicable = false;
            BigDecimal vatAmount     = BigDecimal.ZERO;
            boolean    isSpecialRate = "Y".equals(branch.getIsSpecialRate());

            if (!isSpecialRate && vatConfigOpt.isPresent()) {
                BigDecimal vatPct = vatConfigOpt.get().getPercentage();
                if (vatPct != null && vatPct.compareTo(BigDecimal.ZERO) != 0) {
                    vatApplicable = true;
                    vatAmount = totalChargeAmount
                            .multiply(vatPct)
                            .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);

                    String vatNarration = vatPct.stripTrailingZeros().toPlainString()
                            + "% VAT on Pesalink Settlements dd "
                            + vatDatePart + "_" + sessionName;

                    if (!debits.isEmpty()) {
                        Settlements vatTemplate = debits.getFirst();
                        rows.add(buildRow(vatTemplate, vatAmount, rowNo++, finCycle, periodCode,
                                initDate, currency, vatNarration, glAccount, vatTemplate.getReferenceNumber()));
                    }
                }
            }

            BigDecimal totalCreditAmount = BigDecimal.ZERO;
            for (Settlements s : credits) {
                BigDecimal amt = scaled(s.getSettlementAmount());
                totalCreditAmount = totalCreditAmount.add(amt);
                String narration = formatNarration(null, narrationDate,
                        s.getSenderAccount(), s.getReceiverAccount(), s.getReferenceNumber());
                rows.add(buildRow(s, amt, rowNo++, finCycle, periodCode,
                        initDate, currency, narration, glAccount, s.getReferenceNumber()));
            }

            BigDecimal netSettlement = totalCreditAmount
                    .subtract(totalDebitAmount)
                    .subtract(totalChargeAmount)
                    .subtract(vatAmount);

            ReviewSummary summary = new ReviewSummary(
                    totalCreditAmount, credits.size(),
                    totalDebitAmount,  debits.size(),
                    totalChargeAmount, debits.size(),
                    vatApplicable, vatAmount,
                    netSettlement);

            responses.add(ParticipantResponse.builder()
                    .picCode(pic)
                    .participantName(branch.getName())
                    .rows(rows)
                    .summary(summary)
                    .warning(warning)
                    .build());
        }

        return responses;
    }


    @Override
    public byte[] generate(SettlementProcessRequest request) {
        try {
            ModuleType moduleType = moduleSessionRepository.findById(request.getSessionId())
                    .map(ModuleSession::getModuleType)
                    .orElseThrow(() -> new ResourceValidationException("Invalid session or module"));

            Date parsedDate = parseSettlementDate(request.getSettlementDate());
            ModuleSession session = resolveSession(request.getSessionId());

            List<Settlements> entities = settlementRepository
                    .findAllForSession(request.getModuleTypeId(), request.getSessionId(), parsedDate);

            if (entities.isEmpty()) {
                throw new ResourceValidationException("No settlement records found to generate posting file. Initiate settlement first before generating the file");
            }

            List<TransactionRecord> allCharges = new ArrayList<>();
            getFeesReport(moduleType, request.getSessionId(), request.getSettlementDate(), allCharges);
            List<Fees> feesReport = feesMapper(allCharges);

            List<ParticipantResponse> participantResponses =
                    buildParticipantResponses(entities, request.getSettlementDate(),
                            moduleType, session, feesReport);

            InputStream templateStream = getClass().getClassLoader()
                    .getResourceAsStream("templates/sample_posting_batch.xlsm");
            if (templateStream == null) {
                throw new RuntimeException("Template not found: templates/sample_posting_batch.xlsm");
            }

            XSSFWorkbook workbook = new XSSFWorkbook(templateStream);
            Sheet templateSheet = workbook.getSheetAt(0);
            Row templateRow = templateSheet.getRow(1); // assuming data row for style

            int lastColIndex = templateRow != null ? templateRow.getLastCellNum() - 1 : EXCEL_HEADERS.length;
            Cell templateEnd = templateRow != null ? templateRow.getCell(lastColIndex) : null;
            CellStyle endCellStyle = templateEnd != null ? templateEnd.getCellStyle() : null;
            String endCellValue = (templateEnd != null && templateEnd.getCellType() == CellType.STRING)
                    ? templateEnd.getStringCellValue() : "~~END~~";

            while (workbook.getNumberOfSheets() > 0) workbook.removeSheetAt(0);
            Sheet sheet = workbook.createSheet(sanitizeSheetName(
                    participantResponses.stream()
                            .filter(p -> PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(p.getPicCode())))
                            .findFirst()
                            .map(ParticipantResponse::getParticipantName)
                            .orElse("SETTLEMENT")));


            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < EXCEL_HEADERS.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(EXCEL_HEADERS[i]);
                CellStyle headerStyle = workbook.createCellStyle();
                Font font = workbook.createFont();
                font.setBold(true);
                headerStyle.setFont(font);
                cell.setCellStyle(headerStyle);
            }

            int rowNum = 1;
            int currNo = 1;

            ParticipantResponse primaryResponse = participantResponses.stream()
                    .filter(p -> PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(p.getPicCode())))
                    .findFirst()
                    .orElse(null);

            String primaryBatchNo = generateBatchNo(request.getSettlementDate());

            if (primaryResponse != null) {
                for (ReviewRow r : primaryResponse.getRows()) {
                    Row row = sheet.createRow(rowNum++);
                    writeReviewRowToExcel(row, r, currNo++, lastColIndex,
                            endCellValue, endCellStyle, primaryBatchNo, null);
                }
            }

            for (ParticipantResponse other : participantResponses.stream()
                    .filter(p -> !PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(p.getPicCode())))
                    .toList()) {

                String otherBatchNo = generateBatchNo(request.getSettlementDate());
                for (ReviewRow r : other.getRows()) {
                    Row row = sheet.createRow(rowNum++);
                    writeReviewRowToExcel(row, r, currNo++, lastColIndex,
                            endCellValue, endCellStyle, otherBatchNo,
                            other.getParticipantName());
                }
            }

            Row endRow = sheet.createRow(rowNum);
            for (int i = 0; i <= lastColIndex; i++) {
                Cell cell = endRow.createCell(i);
                if (i == lastColIndex) {
                    cell.setCellValue(endCellValue);
                    if (endCellStyle != null) cell.setCellStyle(endCellStyle);
                } else {
                    cell.setCellValue("");
                }
            }

            for (int i = 0; i <= lastColIndex; i++) {
                sheet.autoSizeColumn(i);
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            workbook.write(bos);
            workbook.close();

            return bos.toByteArray();

        } catch (Exception e) {
            log.error("Failed to generate Pesalink posting file", e);
            throw new RuntimeException("Failed to generate posting file: " + e.getMessage(), e);
        }
    }

    private void writeReviewRowToExcel(Row row, ReviewRow r, int currNo,
                                       int lastColIndex, String endCellValue,
                                       CellStyle endCellStyle, String batchNo,
                                       String overrideInstrumentNo) {
        row.createCell(0).setCellValue("EXTSYS");
        row.createCell(1).setCellValue(batchNo);
        row.createCell(2).setCellValue("0");
        row.createCell(3).setCellValue(currNo);
        row.createCell(4).setCellValue(r.getUploadStat());
        row.createCell(5).setCellValue(r.getFinCycle());
        row.createCell(6).setCellValue(r.getPeriodCode());
        row.createCell(7).setCellValue(r.getCcyCd());
        row.createCell(8).setCellValue(r.getInitiationDate());
        row.createCell(9).setCellValue(r.getAmount().doubleValue());
        row.createCell(10).setCellValue(r.getLcyEquivalent().doubleValue());
        row.createCell(11).setCellValue(r.getExchRate().doubleValue());
        row.createCell(12).setCellValue(r.getAccount());
        row.createCell(13).setCellValue(r.getAccountBranch());
        row.createCell(14).setCellValue(r.getTxnCode());
        row.createCell(15).setCellValue(r.getDrCr());
        row.createCell(16).setCellValue(r.getInitiationDate());
        row.createCell(17).setCellValue(r.getAddlText());

        String instrumentValue = overrideInstrumentNo != null
                ? overrideInstrumentNo
                : r.getInstrumentNo();
        row.createCell(lastColIndex - 1).setCellValue(instrumentValue);

        Cell endCell = row.createCell(lastColIndex);
        endCell.setCellValue(endCellValue);
        if (endCellStyle != null) endCell.setCellStyle(endCellStyle);
    }


    private BigDecimal calculateChargeAmountByBranch(BigDecimal transactionAmount,
                                                     Branch branch,
                                                     ModuleType moduleType) {
        String legacyCode           = branch.getLegacyCode();
        String normalizedLegacyCode = CodeUtils.normalize(legacyCode);
        String strippedLegacyCode   = CodeUtils.stripLeadingZeros(legacyCode);

        RateMaintenance rate = rateMaintenanceRepository
                .findActiveRateByCodeAndModuleAndSubsidiary(
                        legacyCode, moduleType.getId(), moduleType.getSubsidiary().getId())
                .or(() -> rateMaintenanceRepository.findActiveRateByCodeAndModuleAndSubsidiary(
                        normalizedLegacyCode, moduleType.getId(), moduleType.getSubsidiary().getId()))
                .or(() -> rateMaintenanceRepository.findActiveRateByCodeAndModuleAndSubsidiary(
                        strippedLegacyCode, moduleType.getId(), moduleType.getSubsidiary().getId()))
                .orElseThrow(() -> new ResourceValidationException(
                        "No active rate found with code [" + legacyCode + "] "
                                + "for participant [" + branch.getName() + "], "
                                + "module [" + moduleType.getModuleName() + "]. "
                                + "Please configure the rate before processing."));

        RmRanges matchedRange = rate.getRmRanges().stream()
                .filter(r -> transactionAmount.compareTo(r.getLowerLimit()) >= 0
                        && transactionAmount.compareTo(r.getUpperLimit()) <= 0)
                .findFirst()
                .orElseThrow(() -> new ResourceValidationException(
                        "Transaction amount [" + transactionAmount + "] does not fall within "
                                + "any configured range for rate [" + rate.getRateCode() + "] "
                                + "on participant [" + branch.getName() + "]. "
                                + "Please review the rate maintenance ranges."));

        if (matchedRange.getFixedShare() == null) {
            throw new ResourceValidationException(
                    "Fixed share is not set for the matched range in rate ["
                            + rate.getRateCode() + "] covering ["
                            + matchedRange.getLowerLimit() + " - "
                            + matchedRange.getUpperLimit() + "].");
        }

        if (matchedRange.getFixedShare().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        return matchedRange.getFixedShare().setScale(2, RoundingMode.HALF_UP);
    }


    private Branch resolveParticipantBranch(String pic, ModuleType moduleType) {
        String normalizedPic = CodeUtils.normalize(pic);
        String strippedPic   = CodeUtils.stripLeadingZeros(pic);
        Branch branch = branchRepository
                .findByBranchCodeAndTypeAndModuleType_Id(pic, BranchType.PARTICIPANT, moduleType.getId())
                .or(() -> branchRepository.findByBranchCodeAndTypeAndModuleType_Id(
                        normalizedPic, BranchType.PARTICIPANT, moduleType.getId()))
                .or(() -> branchRepository.findByBranchCodeAndTypeAndModuleType_Id(
                        strippedPic, BranchType.PARTICIPANT, moduleType.getId()))
                .orElseThrow(() -> new ResourceValidationException(
                        "Participant PIC [" + pic + "] is not maintained "
                                + "for module [" + moduleType.getModuleName() + "]. "
                                + "Please configure it in participant maintenance before processing."));

        if (branch.getName() == null || branch.getName().isBlank()) {
            throw new ResourceValidationException(
                    "Participant PIC [" + pic + "] is missing a name.");
        }
        if (branch.getLegacyCode() == null || branch.getLegacyCode().isBlank()) {
            throw new ResourceValidationException(
                    "Participant PIC [" + pic + "] (name: " + branch.getName()
                            + ") is missing a legacy code required for charge calculation.");
        }
        if (branch.getSettlementAccount() == null || branch.getSettlementAccount().isBlank()) {
            throw new ResourceValidationException(
                    "Participant PIC [" + pic + "] (name: " + branch.getName()
                            + ") is missing a settlement account.");
        }
        return branch;
    }

    private Optional<Branch> tryResolveParticipantBranch(String pic, ModuleType moduleType) {
        if (pic == null || pic.isBlank()) return Optional.empty();
        String normalizedPic = CodeUtils.normalize(pic);
        String strippedPic   = CodeUtils.stripLeadingZeros(pic);
        return branchRepository
                .findByBranchCodeAndTypeAndModuleType_Id(pic, BranchType.PARTICIPANT, moduleType.getId())
                .or(() -> branchRepository.findByBranchCodeAndTypeAndModuleType_Id(
                        normalizedPic, BranchType.PARTICIPANT, moduleType.getId()))
                .or(() -> branchRepository.findByBranchCodeAndTypeAndModuleType_Id(
                        strippedPic, BranchType.PARTICIPANT, moduleType.getId()));
    }

    private void validateDebitOriginators(List<TransactionRecord> records, ModuleType moduleType) {
        records.stream()
                .filter(r -> r != null && "D".equalsIgnoreCase(r.getTranType()))
                .map(TransactionRecord::getColumnH)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(pic -> resolveParticipantBranch(pic, moduleType));
    }



    @SneakyThrows
    private void populateSettlementRecords(ModuleType moduleType, Long sessionId,
                                           String settlementDate,
                                           List<TransactionRecord> allRecords) {
        for (GlMaintenance gl : moduleType.getGlMaintenances()) {
            FileProcessingResult result = transactionFilePreview
                    .processReconciliationFileWithBalances(
                            SourceType.SETTLEMENT, gl.getId(),
                            settlementDate, sessionId, moduleType);
            if (result != null && result.getTransactions() != null) {
                allRecords.addAll(result.getTransactions());
                log.info("GL {} contributed {} records", gl.getId(),
                        result.getTransactions().size());
            }
        }
    }

    @SneakyThrows
    private void getFeesReport(ModuleType moduleType, Long sessionId,
                               String settlementDate,
                               List<TransactionRecord> allCharges) {
        for (GlMaintenance gl : moduleType.getGlMaintenances()) {
            FileProcessingResult result = transactionFilePreview
                    .processReconciliationFileWithBalances(
                            SourceType.COMMISSION, gl.getId(),
                            settlementDate, sessionId, moduleType);
            if (result != null && result.getTransactions() != null) {
                allCharges.addAll(result.getTransactions());
            }
        }
    }


    private List<Fees> feesMapper(List<TransactionRecord> allCharges) {
        if (allCharges == null || allCharges.isEmpty()) return Collections.emptyList();
        List<Fees> fees = new ArrayList<>();

        String currentPic  = null;
        String currentName = null;

        for (TransactionRecord record : allCharges) {
            String name = extractParticipantName(record);
            String pic  = extractPic(record);

            if (name != null || pic != null) {
                currentPic  = pic;
                currentName = name;
                log.debug("Found participant header: pic={}, name={}", currentPic, currentName);
            }

            BigDecimal feeAmt = record.getFeeAmount() != null
                    && record.getFeeAmount().compareTo(BigDecimal.ZERO) != 0
                    ? record.getFeeAmount() : record.getTranAmount();

            if (feeAmt != null && feeAmt.compareTo(BigDecimal.ZERO) != 0) {
                if (isTotalRow(record)) {
                    log.debug("Skipping total row: amount={}", feeAmt);
                    continue;
                }
                if (currentPic != null || currentName != null) {
                    fees.add(Fees.builder()
                            .participantName(currentName)
                            .pic(currentPic)
                            .transferType(record.getTranType())
                            .feeAmount(feeAmt)
                            .totalFeeAmount(record.getTotalAmount() != null
                                    ? record.getTotalAmount() : record.getFeeAmount())
                            .count(record.getColumnV())
                            .build());
                    log.debug("Added fee entry for pic={}: amount={}", currentPic, feeAmt);
                } else {
                    log.warn("Found detail row without a preceding header row: {}", record);
                }
            }
        }
        return fees;
    }

    private boolean isTotalRow(TransactionRecord record) {
        if (record.getChannel()       != null && record.getChannel().equalsIgnoreCase("TOTAL"))       return true;
        if (record.getTranParticular() != null && record.getTranParticular().equalsIgnoreCase("TOTAL")) return true;
        if (record.getColumnF()       != null && record.getColumnF().equalsIgnoreCase("TOTAL"))       return true;
        return false;
    }

    private String extractParticipantName(TransactionRecord record) {
        if (record.getChannel()       != null && !record.getChannel().isBlank()       && !record.getChannel().equals("\"\""))       return record.getChannel();
        if (record.getTranParticular() != null && !record.getTranParticular().isBlank() && !record.getTranParticular().equals("\"\"")) return record.getTranParticular();
        if (record.getColumnF()       != null && !record.getColumnF().isBlank()       && !record.getColumnF().equals("\"\""))       return record.getColumnF();
        if (record.getAccountNumber() != null && !record.getAccountNumber().isBlank() && !record.getAccountNumber().equals("\"\"")) return record.getAccountNumber();
        return null;
    }

    private String extractPic(TransactionRecord record) {
        if (record.getPaymentTrackingId() != null && !record.getPaymentTrackingId().isBlank() && !record.getPaymentTrackingId().equals("\"\"")) return record.getPaymentTrackingId();
        if (record.getBranch()            != null && !record.getBranch().isBlank()            && !record.getBranch().equals("\"\""))            return record.getBranch();
        if (record.getBranchCode()        != null && !record.getBranchCode().isBlank()        && !record.getBranchCode().equals("\"\""))        return record.getBranchCode();
        if (record.getGlAccount()         != null && !record.getGlAccount().isBlank()         && !record.getGlAccount().equals("\"\""))         return record.getGlAccount();
        if (record.getColumnH()           != null && !record.getColumnH().isBlank()           && !record.getColumnH().equals("\"\""))           return record.getColumnH();
        if (record.getColumnI()           != null && !record.getColumnI().isBlank()           && !record.getColumnI().equals("\"\""))           return record.getColumnI();
        if (record.getColumnG()           != null && !record.getColumnG().isBlank()           && !record.getColumnG().equals("\"\""))           return record.getColumnG();
        return null;
    }



    private List<Settlements> settlementsMapper(List<TransactionRecord> rawRecords,
                                                Date settlementDate,
                                                ModuleType moduleType,
                                                GlMaintenance glMaintenance,
                                                ModuleSession session) {
        if (rawRecords == null || rawRecords.isEmpty()) return Collections.emptyList();
        String currency = glMaintenance.getCurrency().getCurrencyName();

        return rawRecords.stream()
                .filter(Objects::nonNull)
                .map(txn -> Settlements.builder()
                        .transactionType(txn.getTranType())
                        .gl_account(glMaintenance.getGlNumber())
                        .cardNumber(txn.getCardNumber())
                        .settlementDate(settlementDate)
                        .referenceNumber(txn.getRrn())
                        .settlementAmount(txn.getTranAmount())
                        .subsidiary(moduleType.getSubsidiary().getSubsidiaryName())
                        .senderAccount(txn.getColumnF())
                        .receiverAccount(txn.getColumnG())
                        .originatorPic(txn.getColumnH())
                        .receiverPic(txn.getColumnI())
                        .currency(currency)
                        .valueDate(Optional.ofNullable(txn.getColumnR())
                                .map(ldt -> Date.from(ldt.atZone(ZoneId.of("Africa/Nairobi")).toInstant()))
                                .orElse(null))
                        .partTranType(txn.getTranType())
                        .transParticular(txn.getTranParticular())
                        .terminalNumber(txn.getChannel())
                        .glMaintenance(glMaintenance)
                        .moduleType(moduleType)
                        .session(session)
                        .build())
                .toList();
    }



    private ReviewRow buildRow(Settlements s, BigDecimal amount, int currNo,
                               String finCycle, String periodCode, String initDate,
                               String currency, String addlText, String glAccount,
                               String instrumentNo) {
        return ReviewRow.builder()
                .transactionType(s.getTransactionType())
                .glAccount(glAccount)
                .cardNumber(s.getCardNumber())
                .settlementDate(s.getSettlementDate())
                .referenceNumber(s.getReferenceNumber())
                .settlementAmount(s.getSettlementAmount())
                .subsidiary(s.getSubsidiary())
                .currency(s.getCurrency())
                .valueDate(s.getValueDate())
                .partTranType(s.getPartTranType())
                .transParticular(s.getTransParticular())
                .terminalNumber(s.getTerminalNumber())
                .glMaintenanceId(s.getGlMaintenance().getId())
                .moduleTypeId(s.getModuleType().getId())
                .sessionId(s.getSession().getId())
                .sourceCode("")
                .batchNo("")
                .branchCode("0")
                .currNo(currNo)
                .uploadStat("O")
                .finCycle(finCycle)
                .periodCode(periodCode)
                .ccyCd(currency)
                .initiationDate(initDate)
                .amount(amount)
                .lcyEquivalent(amount)
                .exchRate(BigDecimal.ONE)
                .account(glAccount)
                .accountBranch("000")
                .txnCode("ATA")
                .drCr(s.getTransactionType())
                .addlText(addlText)
                .instrumentNo(instrumentNo)
                .build();
    }


    private String formatNarration(String prefix, String dateStr,
                                   String sender, String receiver, String ref) {
        StringBuilder sb = new StringBuilder();
        if (prefix != null && !prefix.isBlank()) sb.append(prefix).append(" ");
        sb.append("IPSL SETTLEMENT ").append(dateStr)
                .append(" Sender ").append(sender != null ? sender : "")
                .append(" Receiver ").append(receiver != null ? receiver : "")
                .append(" Ref ").append(ref);
        return sb.toString();
    }

    private BigDecimal scaled(BigDecimal value) {
        return Optional.ofNullable(value)
                .map(v -> v.setScale(2, RoundingMode.HALF_UP))
                .orElse(BigDecimal.ZERO);
    }

    private String deriveFinCycle(String dateStr) {
        return "FY" + LocalDate.parse(dateStr, INPUT_FMT).getYear();
    }

    private String derivePeriodCode(String dateStr) {
        return LocalDate.parse(dateStr, INPUT_FMT).format(PERIOD_FMT);
    }

    private String formatInitiationDate(String dateStr) {
        return LocalDate.parse(dateStr, INPUT_FMT).format(OUTPUT_FMT);
    }

    private String generateBatchNo(String date) {
        Set<Integer> used = usedBatchNumbers.computeIfAbsent(date, d -> new HashSet<>());
        Random random = new Random();
        int num;
        do { num = 1000 + random.nextInt(9000); } while (used.contains(num));
        used.add(num);
        return String.valueOf(num);
    }

    private String sanitizeSheetName(String name) {
        if (name == null) return "UNKNOWN";
        String s = name.replaceAll("[/\\\\?*\\[\\]:]", "").trim();
        return s.length() > 31 ? s.substring(0, 31) : s;
    }

    private ModuleSession resolveSession(Long sessionId) {
        return moduleSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceValidationException(
                        "Session not found: " + sessionId));
    }

    public Date parseSettlementDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (Exception e) {
            throw new RuntimeException("Invalid settlement date: " + dateStr, e);
        }
    }
}