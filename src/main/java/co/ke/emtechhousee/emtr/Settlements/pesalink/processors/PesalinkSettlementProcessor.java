package co.ke.emtechhousee.emtr.Settlements.pesalink.processors;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconLockRegistry;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.models.RatesConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository.RatesConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenance;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.RateMaintenanceRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges.RmRanges;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.Fees;
import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.NetSettlement;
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
import co.ke.emtechhousee.emtr.Utils.CodeUtils;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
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
import java.time.Instant;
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
    private final RatesConfigRepository ratesConfigRepository;
    private final SettlementRepository settlementRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private final BranchRepository branchRepository;
    private final SettlementCycleSummary settlementCycleSummary;
    private final ReconMgtService reconMgtService;
    private final ReconLockRegistry reconLockRegistry;

    private static final DateTimeFormatter INPUT_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter OUTPUT_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("MMM");

    private static final String[] EXCEL_HEADERS = {
            "SOURCE_CODE", "BATCH_NO", "BRANCH_CODE", "CURR_NO", "UPLOAD_STAT",
            "FIN_CYCLE", "PERIOD_CODE", "CCY_CD", "INITIATION_DATE", "AMOUNT",
            "LCY_EQUIVALENT", "EXCH_RATE", "ACCOUNT", "ACCOUNT_BRANCH", "TXN_CODE",
            "DR_CR", "VALUE_DATE", "ADDL_TEXT", "INSTRUMENT_NO"
    };

    private static final int[] COLUMN_WIDTHS = {
            3000, 3000, 3500, 3000, 3500, 3500, 3500, 3000, 4500, 5000,
            5000, 4000, 6000, 5000, 3500, 3000, 4500, 12000, 8000
    };

    private static final String PRIMARY_PIC = "70";
    private static final String CBK_ACCOUNT = "000000000002";
    private static final String CBK_LABEL   = "CBK SETTLEMENT";

    private final Map<String, Set<Integer>> usedBatchNumbers = new HashMap<>();

    @Transactional
    public void settlePesalink(SettlementProcessRequest request, ModuleType moduleType) {
        long lockKey = ReconHelperMethods.buildLockKey(moduleType.getId());

        try (ReconLockRegistry.LockHandle ignored = reconLockRegistry.acquire(lockKey)) {

            String settlementDate = request.getSettlementDate();
            Long sessionId = request.getSessionId();
            Date parsedDate = parseSettlementDate(settlementDate);
            ModuleSession session = resolveSession(sessionId);
            List<GlMaintenance> glMaintenances = moduleType.getGlMaintenances();
            Instant startTime = Instant.now();

            try {
                reconMgtService.saveReconMgtDetails(moduleType, glMaintenances, parsedDate, startTime, startTime, ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.IN_PROGRESS, session);

                if (settlementRepository.existsByModuleType_IdAndSession_IdAndSettlementDate(moduleType.getId(), sessionId, parsedDate)) {
                    throw new ResourceValidationException("Settlement records for this session and date have already been submitted.");
                }

                List<TransactionRecord> rawRecords = new ArrayList<>();
                populateSettlementRecords(moduleType, sessionId, settlementDate, rawRecords);

                if (rawRecords.isEmpty()) {
                    throw new ResourceValidationException("No settlement records found to save for date: " + settlementDate);
                }

                Map<String, Branch> branchLookup = buildBranchLookup(moduleType);
                validateDebitOriginators(rawRecords, branchLookup, moduleType);

                List<Settlements> entities = settlementsMapper(rawRecords, parsedDate, moduleType, glMaintenances.getFirst(), session);

                settlementRepository.saveAll(entities);

                Instant endTime = Instant.now();

                reconMgtService.saveReconMgtDetails(moduleType, glMaintenances, parsedDate, startTime, endTime, ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.COMPLETED, session);

                log.info("Saved {} Pesalink settlement records for module: {}, session: {}, date: {}", entities.size(), moduleType.getModuleName(), sessionId, settlementDate);

            } catch (Exception e) {
                Instant endTime = Instant.now();

                reconMgtService.saveReconMgtDetails(moduleType, glMaintenances, parsedDate, startTime, endTime, ModuleType.ProcessType.SETTLEMENT, ReconMgtStatus.FAILED, session);

                log.error("Pesalink settlement failed for module: {}, session: {}, date: {}. Reason: {}", moduleType.getModuleName(), sessionId, settlementDate, e.getMessage(), e);

                throw e;
            }

        }
    }

    public List<ParticipantResponse> review(Long moduleTypeId, Long sessionId, String settlementDate, ModuleType moduleType) {
        moduleSessionRepository.findById(sessionId).orElseThrow(() -> new ResourceNotFoundException("Session not found"));

        Date parsedDate = parseSettlementDate(settlementDate);

        List<Settlements> allEntities =
                settlementRepository.findAllForSession(moduleTypeId, sessionId, parsedDate);

        if (allEntities.isEmpty()) {
            throw new ResourceValidationException(
                    "No saved records found. Please save settlement first.");
        }

        List<TransactionRecord> charges = new ArrayList<>();
        getFeesReport(moduleType, sessionId, settlementDate, charges);
        List<Fees> feesReport = feesMapper(charges);

        List<NetSettlement> netSettlements = settlementCycleSummary.netFigures(
                settlementDate, moduleType, sessionId);

        ModuleSession session = resolveSession(sessionId);

        Map<String, Branch>branchLookup = buildBranchLookup(moduleType);
        Map<String, RateMaintenance>rateLookup   = buildRateLookup(moduleType);

        return buildParticipantResponses(allEntities, settlementDate, moduleType, session, feesReport, netSettlements, branchLookup, rateLookup);
    }

    public List<ParticipantResponse> previewReview(SettlementProcessRequest request, ModuleType moduleType) {

        List<TransactionRecord> rawRecords = new ArrayList<>();
        populateSettlementRecords(moduleType, request.getSessionId(), request.getSettlementDate(), rawRecords);

        List<TransactionRecord> charges = new ArrayList<>();
        getFeesReport(moduleType, request.getSessionId(), request.getSettlementDate(), charges);
        List<Fees> feesReport = feesMapper(charges);

        List<NetSettlement> netSettlements = settlementCycleSummary.netFigures(request.getSettlementDate(), moduleType, request.getSessionId());

        if (rawRecords.isEmpty()) {
            throw new ResourceValidationException(
                    "No settlement records found in file for date: " + request.getSettlementDate());
        }

        Map<String, Branch>branchLookup = buildBranchLookup(moduleType);
        Map<String, RateMaintenance>rateLookup   = buildRateLookup(moduleType);

        validateDebitOriginators(rawRecords, branchLookup, moduleType);

        Date          parsedDate = parseSettlementDate(request.getSettlementDate());
        ModuleSession session    = resolveSession(request.getSessionId());
        GlMaintenance gl         = moduleType.getGlMaintenances().getFirst();
        String        currency   = (gl.getCurrencies() != null && !gl.getCurrencies().isEmpty()) 
                                    ? gl.getCurrencies().get(0).getCurrencyName() 
                                    : "KES";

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

        return buildParticipantResponses(shells, request.getSettlementDate(), moduleType,
                session, feesReport, netSettlements, branchLookup, rateLookup);
    }

    @Override
    public byte[] generate(SettlementProcessRequest request) {
        try {
            ModuleType moduleType = moduleSessionRepository.findById(request.getSessionId())
                    .map(ModuleSession::getModuleType)
                    .orElseThrow(() -> new ResourceValidationException("Invalid session or module"));

            Date parsedDate = parseSettlementDate(request.getSettlementDate());
            ModuleSession session = resolveSession(request.getSessionId());

            List<Settlements> entities = settlementRepository.findAllForSession(request.getModuleTypeId(), request.getSessionId(), parsedDate);

            if (entities.isEmpty()) {
                throw new ResourceValidationException(
                        "No settlement records found to generate posting file. " +
                                "Initiate settlement first before generating the file");
            }

            List<TransactionRecord> charges = new ArrayList<>();
            getFeesReport(moduleType, request.getSessionId(), request.getSettlementDate(), charges);
            List<Fees> feesReport = feesMapper(charges);

            List<NetSettlement> netSettlements = settlementCycleSummary.netFigures(request.getSettlementDate(), moduleType, request.getSessionId());

            Map<String, Branch> branchLookup = buildBranchLookup(moduleType);
            Map<String, RateMaintenance> rateLookup = buildRateLookup(moduleType);

            List<ParticipantResponse> participantResponses = buildParticipantResponses(
                    entities, request.getSettlementDate(), moduleType, session,
                    feesReport, netSettlements, branchLookup, rateLookup);

            InputStream templateStream = getClass().getClassLoader()
                    .getResourceAsStream("templates/sample_posting_batch.xlsm");
            if (templateStream == null) {
                throw new RuntimeException("Template not found: templates/sample_posting_batch.xlsm");
            }

            XSSFWorkbook workbook = new XSSFWorkbook(templateStream);
            Sheet templateSheet = workbook.getSheetAt(0);
            Row templateRow = templateSheet.getRow(1);

            int lastColIndex = templateRow != null ? templateRow.getLastCellNum() - 1 : EXCEL_HEADERS.length;
            Cell templateEnd = templateRow != null ? templateRow.getCell(lastColIndex) : null;
            CellStyle endCellStyle = templateEnd != null ? templateEnd.getCellStyle() : null;
            String endCellValue = "~~END~~";

            while (workbook.getNumberOfSheets() > 0) workbook.removeSheetAt(0);

            Sheet sheet = workbook.createSheet(sanitizeSheetName(
                    participantResponses.stream()
                            .filter(p -> PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(p.getPicCode())))
                            .findFirst()
                            .map(ParticipantResponse::getParticipantName)
                            .orElse("SETTLEMENT")));

            Row headerRow = sheet.createRow(0);
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            for (int i = 0; i < EXCEL_HEADERS.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(EXCEL_HEADERS[i]);
                cell.setCellStyle(headerStyle);
            }

            int rowNum = 1;
            int currNo = 1;

            String primaryBatchNo = generateBatchNo(request.getSettlementDate());
            String datePart = LocalDate.parse(request.getSettlementDate(), INPUT_FMT)
                    .format(DateTimeFormatter.ofPattern("ddMMyyyy"));
            String sessionName = session.getSessionName();


            ParticipantResponse primaryResponse = participantResponses.stream()
                    .filter(p -> PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(p.getPicCode())))
                    .findFirst().orElse(null);

            if (primaryResponse != null) {
                for (ReviewRow r : primaryResponse.getRows()) {
                    if (r.getAddlText() != null && r.getAddlText().contains("% VAT")) {
                        continue;
                    }
                    writeReviewRowToExcel(sheet.createRow(rowNum++), r, currNo++,
                            lastColIndex, endCellValue, endCellStyle, primaryBatchNo, null);
                }

                ReviewRow vatRow = primaryResponse.getRows().stream()
                        .filter(r -> r.getAddlText() != null && r.getAddlText().contains("% VAT"))
                        .findFirst().orElse(null);

                if (vatRow != null) {
                    writeReviewRowToExcel(sheet.createRow(rowNum++), vatRow, currNo++,
                            lastColIndex, endCellValue, endCellStyle, primaryBatchNo, datePart);
                }
            }

            for (ParticipantResponse other : participantResponses.stream()
                    .filter(p -> !PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(p.getPicCode()))
                            && !CBK_ACCOUNT.equals(p.getPicCode()))
                    .toList()) {

                BigDecimal netSettlement = other.getSummary().netSettlement();
                if (netSettlement == null || netSettlement.compareTo(BigDecimal.ZERO) == 0) continue;

                ReviewRow template = other.getRows().isEmpty() ? null : other.getRows().getFirst();
                if (template == null) continue;

                String participantName = other.getParticipantName() != null
                        ? other.getParticipantName().trim() : "PARTICIPANT";

                String narration = participantName + " Pesalink Settlements dd "
                        + datePart + "_" + sessionName;

                String branchCode = "000";
                if (template.getAccount() != null && !template.getAccount().isBlank()) {
                    String acc = template.getAccount().trim();
                    if (acc.length() >= 3) {
                        branchCode = acc.substring(0, 3);
                    } else {
                        branchCode = acc;
                    }
                }

                ReviewRow netRow = ReviewRow.builder()
                        .uploadStat(template.getUploadStat())
                        .finCycle(template.getFinCycle())
                        .periodCode(template.getPeriodCode())
                        .ccyCd(template.getCcyCd())
                        .initiationDate(template.getInitiationDate())
                        .amount(netSettlement.abs())
                        .lcyEquivalent(netSettlement.abs())
                        .exchRate(BigDecimal.ONE)
                        .account(template.getAccount())
                        .accountBranch(branchCode)
                        .txnCode(template.getTxnCode())
                        .drCr(netSettlement.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D")
                        .addlText(narration)
                        .instrumentNo("")
                        .build();

                writeReviewRowToExcel(sheet.createRow(rowNum++), netRow, currNo++,
                        lastColIndex, endCellValue, endCellStyle,
                        generateBatchNo(request.getSettlementDate()), null);
            }

            ParticipantResponse cbkResponse = participantResponses.stream()
                    .filter(p -> CBK_ACCOUNT.equals(p.getPicCode()))
                    .findFirst().orElse(null);

            if (cbkResponse != null && !cbkResponse.getRows().isEmpty()) {
                ReviewRow originalCbk = cbkResponse.getRows().getFirst();

                String oppositeDrCr = "D".equalsIgnoreCase(originalCbk.getDrCr()) ? "C" : "D";
                String cbkNarration = "CBK NET SETTLEMENT " + datePart + "_" + sessionName;

                ReviewRow cbkRow = ReviewRow.builder()
                        .sourceCode("EXTSYS")
                        .batchNo(generateBatchNo(request.getSettlementDate()))
                        .branchCode("0")
                        .currNo(currNo++)
                        .uploadStat("O")
                        .finCycle(originalCbk.getFinCycle())
                        .periodCode(originalCbk.getPeriodCode())
                        .ccyCd(originalCbk.getCcyCd())
                        .initiationDate(originalCbk.getInitiationDate())
                        .amount(originalCbk.getAmount())
                        .lcyEquivalent(originalCbk.getLcyEquivalent())
                        .exchRate(BigDecimal.ONE)
                        .account(CBK_ACCOUNT)
                        .accountBranch("000")
                        .txnCode("ATA")
                        .drCr(oppositeDrCr)
                        .addlText(cbkNarration)
                        .instrumentNo("")
                        .build();

                writeReviewRowToExcel(sheet.createRow(rowNum++), cbkRow, currNo,
                        lastColIndex, endCellValue, endCellStyle,
                        generateBatchNo(request.getSettlementDate()), null);
            }

            Row endRow = sheet.createRow(rowNum);
            for (int i = 0; i <= lastColIndex; i++) {
                Cell cell = endRow.createCell(i);
                cell.setCellValue("~~END~~");
                if (endCellStyle != null) {
                    cell.setCellStyle(endCellStyle);
                }
            }

            applyFixedColumnWidths(sheet, lastColIndex);

            String fileName = "PESALINK_SETTLEMENT_" + datePart + "_" + sessionName + ".xlsx";
            log.info("Generated Pesalink posting file: {}", fileName);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            workbook.write(bos);
            workbook.close();
            return bos.toByteArray();

        } catch (Exception e) {
            log.error("Failed to generate Pesalink posting file", e);
            throw new ResourceValidationException(e.getMessage());
        }
    }

    public byte[] generateForParticipant(SettlementProcessRequest request, String picCode) {
        try {
            ModuleType moduleType = moduleSessionRepository.findById(request.getSessionId())
                    .map(ModuleSession::getModuleType)
                    .orElseThrow(() -> new ResourceValidationException("Invalid session or module"));

            Date          parsedDate = parseSettlementDate(request.getSettlementDate());
            ModuleSession session    = resolveSession(request.getSessionId());

            List<Settlements> entities = settlementRepository
                    .findAllForSession(request.getModuleTypeId(), request.getSessionId(), parsedDate);

            if (entities.isEmpty()) {
                throw new ResourceValidationException(
                        "No settlement records found. Initiate settlement first.");
            }

            List<TransactionRecord> charges = new ArrayList<>();
            getFeesReport(moduleType, request.getSessionId(), request.getSettlementDate(), charges);
            List<Fees> feesReport = feesMapper(charges);

            List<NetSettlement> netSettlements = settlementCycleSummary.netFigures(
                    request.getSettlementDate(), moduleType, request.getSessionId());

            Map<String, Branch>          branchLookup = buildBranchLookup(moduleType);
            Map<String, RateMaintenance> rateLookup   = buildRateLookup(moduleType);

            List<ParticipantResponse> allResponses = buildParticipantResponses(
                    entities, request.getSettlementDate(), moduleType, session,
                    feesReport, netSettlements, branchLookup, rateLookup);

            ParticipantResponse target = allResponses.stream()
                    .filter(p -> CodeUtils.normalize(p.getPicCode()).equals(CodeUtils.normalize(picCode))
                            || CodeUtils.stripLeadingZeros(p.getPicCode()).equals(CodeUtils.stripLeadingZeros(picCode)))
                    .findFirst()
                    .orElseThrow(() -> new ResourceValidationException(
                            "No settlement data found for PIC: " + picCode));

            return buildParticipantExcel(target, request.getSettlementDate());

        } catch (ResourceValidationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to generate participant posting file for PIC: {}", picCode, e);
            throw new RuntimeException("Failed to generate file: " + e.getMessage(), e);
        }
    }


    private List<ParticipantResponse> buildParticipantResponses(List<Settlements> entities, String settlementDate, ModuleType moduleType, ModuleSession session, List<Fees> feesReport, List<NetSettlement> netSettlements, Map<String, Branch> branchLookup, Map<String, RateMaintenance> rateLookup) {
        String finCycle      = deriveFinCycle(settlementDate);
        String periodCode    = derivePeriodCode(settlementDate);
        String initDate      = formatInitiationDate(settlementDate);
        String narrationDate = LocalDate.parse(settlementDate, INPUT_FMT).format(DateTimeFormatter.ofPattern("dd-MM-yyyy"));
        String vatDatePart   = LocalDate.parse(settlementDate, INPUT_FMT)
                .format(DateTimeFormatter.ofPattern("ddMMyyyy"));
        String currency      = moduleType.getGlMaintenances().getFirst().getCurrencies().getFirst().getCurrencyName();
        String sessionName   = session.getSessionName();

        Branch pic70Branch = resolveBranchFromLookup(PRIMARY_PIC, branchLookup, moduleType);

        Optional<RatesConfig> vatConfigOpt = ratesConfigRepository
                .findActiveByModuleTypeAndRateType(moduleType.getId(), RateType.SETTLEMENT);

        Map<String, Branch>            picBranchMap   = new LinkedHashMap<>();
        Map<String, List<Settlements>> picEntitiesMap = new LinkedHashMap<>();

        for (Settlements s : entities) {
            Branch branch;
            if ("D".equalsIgnoreCase(s.getTransactionType())) {
                branch = resolveBranchFromLookup(s.getOriginatorPic(), branchLookup, moduleType);
            } else {
                branch = tryResolveBranchFromLookup(s.getReceiverPic(), branchLookup)
                        .orElse(pic70Branch);
            }
            String pic = branch.getBranchCode();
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

        BigDecimal cbkRawNetFigure = BigDecimal.ZERO;
        String     cbkRawTranType  = "C";
        if (netSettlements != null && !netSettlements.isEmpty()) {
            NetSettlement cbkNet = netSettlements.getFirst();
            if (cbkNet.getNetFigure() != null) {
                cbkRawNetFigure = cbkNet.getNetFigure().setScale(2, RoundingMode.HALF_UP);
                cbkRawTranType  = cbkNet.getType() != null ? cbkNet.getType() : "C";
            }
        }

        BigDecimal totalFeesAndVat = feesReport == null ? BigDecimal.ZERO :
                feesReport.stream()
                .map(f -> f.getTotalFeeAmount() != null ? f.getTotalFeeAmount()
                          : (f.getFeeAmount() != null ? f.getFeeAmount() : BigDecimal.ZERO))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        BigDecimal cbkNetToSettle;
        if ("D".equalsIgnoreCase(cbkRawTranType) || cbkRawNetFigure.compareTo(BigDecimal.ZERO) < 0) {
            cbkNetToSettle = cbkRawNetFigure.abs().add(totalFeesAndVat).negate();
        } else {
            cbkNetToSettle = cbkRawNetFigure.subtract(totalFeesAndVat);
        }
        String cbkNetTranType = cbkNetToSettle.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D";

        List<ParticipantResponse> responses = new ArrayList<>();

        for (Map.Entry<String, List<Settlements>> entry : picEntitiesMap.entrySet()) {
            String            pic     = entry.getKey();
            Branch            branch  = picBranchMap.get(pic);
            List<Settlements> picList = entry.getValue();
            String            glAcc   = branch.getSettlementAccount();

            List<Settlements> debits  = picList.stream()
                    .filter(s -> "D".equalsIgnoreCase(s.getTransactionType())).toList();
            List<Settlements> credits = picList.stream()
                    .filter(s -> "C".equalsIgnoreCase(s.getTransactionType())).toList();

            List<ReviewRow> rows  = new ArrayList<>();
            int             rowNo = 1;

            BigDecimal totalDebitAmount  = BigDecimal.ZERO;
            BigDecimal totalChargeAmount = BigDecimal.ZERO;

            for (Settlements s : debits) {
                BigDecimal amt = scaled(s.getSettlementAmount());
                totalDebitAmount = totalDebitAmount.add(amt);

                String narration = formatNarration(null, narrationDate,
                        s.getSenderAccount(), s.getReceiverAccount(), s.getReferenceNumber());
                rows.add(buildRow(s, amt, rowNo++, finCycle, periodCode,
                        initDate, currency, narration, glAcc, s.getReferenceNumber()));

                BigDecimal chargeAmt = calculateChargeAmountFromLookup(amt, branch, rateLookup, moduleType);
                totalChargeAmount = totalChargeAmount.add(chargeAmt);
            }

            Fees       reportFee         = feesReportMap.get(CodeUtils.stripLeadingZeros(pic));
            BigDecimal reportedFeeAmount = reportFee != null ? reportFee.getFeeAmount() : null;
            String     warning           = null;
            boolean    useReportedFee    = false;

            if (reportedFeeAmount != null) {
                BigDecimal diff = totalChargeAmount.subtract(reportedFeeAmount).abs();
                if (diff.compareTo(BigDecimal.valueOf(0.01)) > 0) {
                    warning = "The fees report does not reflect what the system calculated. "
                            + "(Calculated: " + totalChargeAmount + ", Reported: " + reportedFeeAmount + ")";
                    if (!PRIMARY_PIC.equals(CodeUtils.stripLeadingZeros(pic))) {
                        useReportedFee = true;
                        totalChargeAmount = reportedFeeAmount;
                    }
                }
            } else {
                warning = "No fee report entry found for PIC " + pic;
            }

            if (useReportedFee) {
                if (!debits.isEmpty() && totalChargeAmount.compareTo(BigDecimal.ZERO) != 0) {
                    rows.add(buildRow(debits.getFirst(), totalChargeAmount, rowNo++, finCycle,
                            periodCode, initDate, currency, "Charges for PIC " + pic,
                            glAcc, debits.getFirst().getReferenceNumber()));
                }
            } else {
                for (Settlements s : debits) {
                    BigDecimal chargeAmt = calculateChargeAmountFromLookup(
                            scaled(s.getSettlementAmount()), branch, rateLookup, moduleType);
                    if (chargeAmt.compareTo(BigDecimal.ZERO) == 0) continue;
                    String narration = formatNarration("Charges", narrationDate,
                            s.getSenderAccount(), s.getReceiverAccount(), s.getReferenceNumber());
                    rows.add(buildRow(s, chargeAmt, rowNo++, finCycle, periodCode,
                            initDate, currency, narration, glAcc, s.getReferenceNumber()));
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
                                initDate, currency, vatNarration, glAcc,
                                vatTemplate.getReferenceNumber()));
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
                        initDate, currency, narration, glAcc, s.getReferenceNumber()));
            }

            BigDecimal netSettlement = totalCreditAmount
                    .subtract(totalDebitAmount)
                    .subtract(totalChargeAmount)
                    .subtract(vatAmount);

            responses.add(ParticipantResponse.builder()
                    .picCode(pic)
                    .participantName(branch.getName())
                    .rows(rows)
                    .summary(new ReviewSummary(
                            totalCreditAmount, credits.size(),
                            totalDebitAmount,  debits.size(),
                            totalChargeAmount, debits.size(),
                            vatApplicable, vatAmount,
                            netSettlement))
                    .warning(warning)
                    .build());
        }

        responses.add(buildCbkParticipantResponse(
                cbkRawNetFigure, cbkRawTranType,
                cbkNetToSettle, cbkNetTranType,
                totalFeesAndVat, finCycle, periodCode, initDate, currency, settlementDate));

        return responses;
    }

    private ParticipantResponse buildCbkParticipantResponse(BigDecimal rawNetFigure, String rawTranType, BigDecimal netToSettle, String netTranType, BigDecimal totalFeesAndVat, String finCycle, String periodCode, String initDate, String currency, String settlementDate) {

        BigDecimal absNetToSettle = netToSettle.abs();

        ReviewRow cbkRow = ReviewRow.builder()
                .sourceCode("EXTSYS")
                .batchNo("")
                .branchCode("0")
                .currNo(1)
                .uploadStat("O")
                .finCycle(finCycle)
                .periodCode(periodCode)
                .ccyCd(currency)
                .initiationDate(initDate)
                .amount(absNetToSettle)
                .lcyEquivalent(absNetToSettle)
                .exchRate(BigDecimal.ONE)
                .account(CBK_ACCOUNT)
                .accountBranch("000")
                .txnCode("ATA")
                .drCr(netTranType)
                .addlText("CBK NET SETTLEMENT " + settlementDate)
                .instrumentNo(CBK_LABEL)
                .transactionType(netTranType)
                .glAccount(CBK_ACCOUNT)
                .referenceNumber(CBK_LABEL)
                .settlementAmount(absNetToSettle)
                .currency(currency)
                .partTranType(netTranType)
                .transParticular("CBK NET SETTLEMENT")
                .build();

        boolean isDebit = "D".equalsIgnoreCase(rawTranType);
        ReviewSummary cbkSummary = new ReviewSummary(
                isDebit ? BigDecimal.ZERO : rawNetFigure.abs(),
                isDebit ? 0 : 1,
                isDebit ? rawNetFigure.abs() : BigDecimal.ZERO,
                isDebit ? 1 : 0,
                totalFeesAndVat, 0,
                false, BigDecimal.ZERO,
                netToSettle);

        String cbkInfo = String.format(
                "CBK Settlement Figure (net from file): %s [%s] | Total Fees+VAT applied: %s | Net to settle at CBK (%s): %s",
                rawNetFigure.toPlainString(), rawTranType,
                totalFeesAndVat.toPlainString(),
                netTranType, netToSettle.toPlainString());

        return ParticipantResponse.builder()
                .picCode(CBK_ACCOUNT)
                .participantName(CBK_LABEL)
                .rows(List.of(cbkRow))
                .summary(cbkSummary)
                .warning(cbkInfo)
                .build();
    }

    // ==================== HELPER METHODS ====================

    private BigDecimal calculateChargeAmountFromLookup(BigDecimal transactionAmount,
                                                       Branch branch,
                                                       Map<String, RateMaintenance> rateLookup,
                                                       ModuleType moduleType) {
        String legacyCode = branch.getLegacyCode();

        RateMaintenance rate = rateLookup.get(legacyCode);
        if (rate == null) rate = rateLookup.get(CodeUtils.normalize(legacyCode));
        if (rate == null) rate = rateLookup.get(CodeUtils.stripLeadingZeros(legacyCode));

        if (rate == null) {
            throw new ResourceValidationException(
                    "No active rate found with code [" + legacyCode + "] for participant [" +
                            branch.getName() + "], module [" + moduleType.getModuleName() + "].");
        }

        RateMaintenance finalRate = rate;
        RmRanges matchedRange = rate.getRmRanges().stream()
                .filter(r -> transactionAmount.compareTo(r.getLowerLimit()) >= 0
                        && transactionAmount.compareTo(r.getUpperLimit()) <= 0)
                .findFirst()
                .orElseThrow(() -> new ResourceValidationException(
                        "Transaction amount [" + transactionAmount + "] does not fall within any configured range for rate [" +
                                finalRate.getRateCode() + "] on participant [" + branch.getName() + "]."));

        if (matchedRange.getFixedShare() == null) {
            throw new ResourceValidationException(
                    "Fixed share is not set for the matched range in rate [" + rate.getRateCode() + "].");
        }

        if (matchedRange.getFixedShare().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return matchedRange.getFixedShare().setScale(2, RoundingMode.HALF_UP);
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

        String currentPic = null;
        String currentName = null;

        for (TransactionRecord record : allCharges) {
            String name = extractParticipantName(record);
            String pic = extractPic(record);

            if (name != null || pic != null) {
                currentPic = pic;
                currentName = name;
            }

            BigDecimal feeAmt = record.getFeeAmount() != null && record.getFeeAmount().compareTo(BigDecimal.ZERO) != 0
                    ? record.getFeeAmount() : record.getTranAmount();

            if (feeAmt != null && feeAmt.compareTo(BigDecimal.ZERO) != 0) {
                if (isTotalRow(record)) continue;

                if (currentPic != null || currentName != null) {
                    fees.add(Fees.builder()
                            .participantName(currentName)
                            .pic(currentPic)
                            .transferType(record.getTranType())
                            .feeAmount(feeAmt)
                            .totalFeeAmount(record.getTotalAmount() != null ? record.getTotalAmount() : record.getFeeAmount())
                            .count(record.getColumnV())
                            .build());
                }
            }
        }
        return fees;
    }

    private boolean isTotalRow(TransactionRecord record) {
        return (record.getChannel() != null && record.getChannel().equalsIgnoreCase("TOTAL")) ||
                (record.getTranParticular() != null && record.getTranParticular().equalsIgnoreCase("TOTAL")) ||
                (record.getColumnF() != null && record.getColumnF().equalsIgnoreCase("TOTAL"));
    }

    private String extractParticipantName(TransactionRecord record) {
        if (record.getChannel() != null && !record.getChannel().isBlank() && !record.getChannel().equals("\"\""))
            return record.getChannel();
        if (record.getTranParticular() != null && !record.getTranParticular().isBlank() && !record.getTranParticular().equals("\"\""))
            return record.getTranParticular();
        if (record.getColumnF() != null && !record.getColumnF().isBlank() && !record.getColumnF().equals("\"\""))
            return record.getColumnF();
        if (record.getAccountNumber() != null && !record.getAccountNumber().isBlank() && !record.getAccountNumber().equals("\"\""))
            return record.getAccountNumber();
        return null;
    }

    private String extractPic(TransactionRecord record) {
        if (record.getPaymentTrackingId() != null && !record.getPaymentTrackingId().isBlank() && !record.getPaymentTrackingId().equals("\"\""))
            return record.getPaymentTrackingId();
        if (record.getBranch() != null && !record.getBranch().isBlank() && !record.getBranch().equals("\"\""))
            return record.getBranch();
        if (record.getBranchCode() != null && !record.getBranchCode().isBlank() && !record.getBranchCode().equals("\"\""))
            return record.getBranchCode();
        if (record.getGlAccount() != null && !record.getGlAccount().isBlank() && !record.getGlAccount().equals("\"\""))
            return record.getGlAccount();
        if (record.getColumnH() != null && !record.getColumnH().isBlank() && !record.getColumnH().equals("\"\""))
            return record.getColumnH();
        if (record.getColumnI() != null && !record.getColumnI().isBlank() && !record.getColumnI().equals("\"\""))
            return record.getColumnI();
        if (record.getColumnG() != null && !record.getColumnG().isBlank() && !record.getColumnG().equals("\"\""))
            return record.getColumnG();
        return null;
    }

    private List<Settlements> settlementsMapper(List<TransactionRecord> rawRecords,
                                                Date settlementDate,
                                                ModuleType moduleType,
                                                GlMaintenance glMaintenance,
                                                ModuleSession session) {
        if (rawRecords == null || rawRecords.isEmpty()) return Collections.emptyList();
        String currency = (glMaintenance.getCurrencies() != null && !glMaintenance.getCurrencies().isEmpty()) 
                            ? glMaintenance.getCurrencies().get(0).getCurrencyName() 
                            : "KES";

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
        row.createCell(lastColIndex - 1).setCellValue(
                overrideInstrumentNo != null ? overrideInstrumentNo : r.getInstrumentNo());
        Cell endCell = row.createCell(lastColIndex);
        endCell.setCellValue(endCellValue);
        if (endCellStyle != null) endCell.setCellStyle(endCellStyle);
    }

    private void applyFixedColumnWidths(Sheet sheet, int lastColIndex) {
        for (int i = 0; i < COLUMN_WIDTHS.length && i <= lastColIndex; i++) {
            sheet.setColumnWidth(i, COLUMN_WIDTHS[i]);
        }
        for (int i = COLUMN_WIDTHS.length; i <= lastColIndex; i++) {
            sheet.setColumnWidth(i, 4000);
        }
    }

    private byte[] buildParticipantExcel(ParticipantResponse participant,
                                         String settlementDate) throws Exception {
        XSSFWorkbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet(sanitizeSheetName(participant.getParticipantName()));

        CellStyle headerStyle = workbook.createCellStyle();
        Font headerFont = workbook.createFont();
        headerFont.setBold(true);
        headerStyle.setFont(headerFont);

        CellStyle summaryLabelStyle = workbook.createCellStyle();
        Font summaryFont = workbook.createFont();
        summaryFont.setBold(true);
        summaryLabelStyle.setFont(summaryFont);

        CellStyle highlightStyle = workbook.createCellStyle();
        Font highlightFont = workbook.createFont();
        highlightFont.setBold(true);
        highlightFont.setColor(IndexedColors.DARK_GREEN.getIndex());
        highlightStyle.setFont(highlightFont);

        int rowNum = 0;
        Row headerRow = sheet.createRow(rowNum++);
        for (int i = 0; i < EXCEL_HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(EXCEL_HEADERS[i]);
            cell.setCellStyle(headerStyle);
        }

        String batchNo = generateBatchNo(settlementDate);
        int currNo = 1;
        for (ReviewRow r : participant.getRows()) {
            writeReviewRowToExcel(sheet.createRow(rowNum++), r, currNo++,
                    EXCEL_HEADERS.length - 1, "", null, batchNo,
                    participant.getParticipantName());
        }

        rowNum++;
        for (String[] pair : getSummaryRows(participant)) {
            Row row = sheet.createRow(rowNum++);
            Cell labelCell = row.createCell(0);
            labelCell.setCellValue(pair[0]);
            labelCell.setCellStyle("Net Settlement".equals(pair[0]) ? highlightStyle : summaryLabelStyle);
            Cell valueCell = row.createCell(1);
            valueCell.setCellValue(pair[1]);
            if ("Net Settlement".equals(pair[0])) valueCell.setCellStyle(highlightStyle);
        }

        applyFixedColumnWidths(sheet, EXCEL_HEADERS.length - 1);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        workbook.write(bos);
        workbook.close();
        return bos.toByteArray();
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
        do {
            num = 1000 + random.nextInt(9000);
        } while (used.contains(num));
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
                .orElseThrow(() -> new ResourceValidationException("Session not found: " + sessionId));
    }

    public Date parseSettlementDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (Exception e) {
            throw new RuntimeException("Invalid settlement date: " + dateStr, e);
        }
    }

    private Map<String, Branch> buildBranchLookup(ModuleType moduleType) {
        List<Branch> all = branchRepository
                .findAllByTypeAndModuleType_Id(BranchType.PARTICIPANT, moduleType.getId());

        Map<String, Branch> map = new HashMap<>(all.size() * 6);
        for (Branch b : all) {
            String code = b.getBranchCode();
            if (code == null) continue;
            map.putIfAbsent(code, b);
            map.putIfAbsent(CodeUtils.normalize(code), b);
            map.putIfAbsent(CodeUtils.stripLeadingZeros(code), b);
        }
        return map;
    }

    private Map<String, RateMaintenance> buildRateLookup(ModuleType moduleType) {
        List<RateMaintenance> all = rateMaintenanceRepository
                .findAllActiveByModuleType_IdAndSubsidiary_Id(moduleType.getId(),
                        moduleType.getSubsidiary().getId());

        Map<String, RateMaintenance> map = new HashMap<>(all.size() * 6);
        for (RateMaintenance r : all) {
            String code = r.getRateCode();
            if (code == null) continue;
            map.putIfAbsent(code, r);
            map.putIfAbsent(CodeUtils.normalize(code), r);
            map.putIfAbsent(CodeUtils.stripLeadingZeros(code), r);
        }
        return map;
    }

    private Branch resolveBranchFromLookup(String pic, Map<String, Branch> lookup,
                                           ModuleType moduleType) {
        Branch branch = lookup.get(pic);
        if (branch == null) branch = lookup.get(CodeUtils.normalize(pic));
        if (branch == null) branch = lookup.get(CodeUtils.stripLeadingZeros(pic));

        if (branch == null) {
            throw new ResourceValidationException(
                    "Participant PIC [" + pic + "] is not maintained for module [" +
                            moduleType.getModuleName() + "].");
        }
        if (branch.getName() == null || branch.getName().isBlank()) {
            throw new ResourceValidationException("Participant PIC [" + pic + "] is missing a name.");
        }
        if (branch.getLegacyCode() == null || branch.getLegacyCode().isBlank()) {
            throw new ResourceValidationException(
                    "Participant PIC [" + pic + "] (name: " + branch.getName() + ") is missing a legacy code.");
        }
        if (branch.getSettlementAccount() == null || branch.getSettlementAccount().isBlank()) {
            throw new ResourceValidationException(
                    "Participant PIC [" + pic + "] (name: " + branch.getName() + ") is missing a settlement account.");
        }
        return branch;
    }

    private Optional<Branch> tryResolveBranchFromLookup(String pic, Map<String, Branch> lookup) {
        if (pic == null || pic.isBlank()) return Optional.empty();
        Branch b = lookup.get(pic);
        if (b == null) b = lookup.get(CodeUtils.normalize(pic));
        if (b == null) b = lookup.get(CodeUtils.stripLeadingZeros(pic));
        return Optional.ofNullable(b);
    }

    private void validateDebitOriginators(List<TransactionRecord> records,
                                          Map<String, Branch> branchLookup,
                                          ModuleType moduleType) {
        records.stream()
                .filter(r -> r != null && "D".equalsIgnoreCase(r.getTranType()))
                .map(TransactionRecord::getColumnH)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(pic -> resolveBranchFromLookup(pic, branchLookup, moduleType));
    }

    private static String[][] getSummaryRows(ParticipantResponse participant) {
        ReviewSummary summary = participant.getSummary();
        return new String[][]{
                {"Total Credit Amount", summary.totalCreditAmount() != null ? summary.totalCreditAmount().toPlainString() : "0.00"},
                {"Total Credit Count",  String.valueOf(summary.totalCreditCount())},
                {"Total Debit Amount",  summary.totalDebitAmount()  != null ? summary.totalDebitAmount().toPlainString()  : "0.00"},
                {"Total Debit Count",   String.valueOf(summary.totalDebitCount())},
                {"Total Charges",       summary.totalChargeAmount() != null ? summary.totalChargeAmount().toPlainString() : "0.00"},
                {"VAT Applicable",      summary.vatApplicable() ? "YES" : "NO"},
                {"VAT Amount",          summary.vatAmount()          != null ? summary.vatAmount().toPlainString()         : "0.00"},
                {"Net Settlement",      summary.netSettlement()      != null ? summary.netSettlement().toPlainString()     : "0.00"},
        };
    }
}