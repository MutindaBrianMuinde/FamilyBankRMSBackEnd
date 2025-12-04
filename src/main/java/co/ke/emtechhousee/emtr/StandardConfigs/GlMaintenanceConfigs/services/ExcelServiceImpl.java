package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;

import co.ke.emtechhousee.emtr.exceptions.custom.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ProcessType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;
import java.math.BigDecimal;


@Service
@RequiredArgsConstructor
public class ExcelServiceImpl implements ExcelService {

    private final GlMaintenanceService glMaintenanceService;
    private final SubsidiaryConfigRepo subsidiaryRepository;
    private final CurrencyRepository currencyRepository;
    private final ModuleTypeRepo moduleTypeRepository;

    private static final List<String> TEMPLATE_HEADERS = Arrays.asList(
            "GL Name", "GL Number", "Statement Account Number", 
            "Subsidiary", "Currency", "Module Type",
            "Process Type", "Recon Type", "Variance Check", "Auto Posting",
            "Posting File", "Tolerance", "Access Fee", "Status"
    );

    @Override
    public Resource downloadTemplate() {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            Sheet sheet = workbook.createSheet("GL Maintenance");

            // Fetch data from database
            List<Subsidiary> subsidiaries = subsidiaryRepository.findAll();
            List<Currency> currencies = currencyRepository.findAll();
            List<ModuleType> moduleTypes = moduleTypeRepository.findAll();

            // ============================
            // HEADER STYLING
            // ============================
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setBorderBottom(BorderStyle.THIN);
            headerStyle.setBorderTop(BorderStyle.THIN);
            headerStyle.setBorderLeft(BorderStyle.THIN);
            headerStyle.setBorderRight(BorderStyle.THIN);

            // Create header row
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < TEMPLATE_HEADERS.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(TEMPLATE_HEADERS.get(i));
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(i, 5000);
            }

            // ============================
            // INSTRUCTION ROW
            // ============================
            Row instructionRow = sheet.createRow(1);
            CellStyle instructionStyle = workbook.createCellStyle();
            Font instructionFont = workbook.createFont();
            instructionFont.setItalic(true);
            instructionFont.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
            instructionStyle.setFont(instructionFont);

            String[] instructions = {
                    "Required", "Required", "Optional",
                    "Select from dropdown", "Select from dropdown", "Select from dropdown",
                    "SETTLEMENT or RECONCILIATION", "CARDS/MOBILE/NOSTROS/IMTS/ATM/CONTROLLED",
                    "true/false", "true/false", "true/false",
                    "number", "number", "true/false"
            };

            for (int i = 0; i < instructions.length; i++) {
                Cell cell = instructionRow.createCell(i);
                cell.setCellValue(instructions[i]);
                cell.setCellStyle(instructionStyle);
            }

            // ============================
            // SAMPLE ROW
            // ============================
            Row sampleRow = sheet.createRow(2);
            Object[] sampleData = {
                    "Mastercard/Visa", "0001234567", "ACC-12345",
                    !subsidiaries.isEmpty() ? subsidiaries.get(0).getSubsidiaryName() : "Subsidiary Name",
                    !currencies.isEmpty() ? currencies.get(0).getCurrencyName() : "Currency Name",
                    !moduleTypes.isEmpty() ? moduleTypes.get(0).getModuleName() : "Module Name",
                    "SETTLEMENT", "CARDS", false, true,
                    false, 100, 50, true
            };

            for (int i = 0; i < sampleData.length; i++) {
                Cell cell = sampleRow.createCell(i);
                if (sampleData[i] instanceof String)
                    cell.setCellValue((String) sampleData[i]);
                else if (sampleData[i] instanceof Long)
                    cell.setCellValue(((Long) sampleData[i]).doubleValue());
                else if (sampleData[i] instanceof Boolean)
                    cell.setCellValue((Boolean) sampleData[i]);
                else if (sampleData[i] instanceof Integer)
                    cell.setCellValue(((Integer) sampleData[i]).doubleValue());
            }

            // ============================
            // DROPDOWN VALIDATION
            // ============================
            DataValidationHelper helper = sheet.getDataValidationHelper();

            /* ================================
             * DATABASE DROPDOWNS
             * ================================ */

            // Subsidiary dropdown (Column 3)
            if (!subsidiaries.isEmpty()) {
                String[] subsidiaryNames = subsidiaries.stream()
                        .filter(s -> s.getStatus() != null && s.getStatus())
                        .map(Subsidiary::getSubsidiaryName)
                        .toArray(String[]::new);

                if (subsidiaryNames.length > 0) {
                    DataValidationConstraint subsidiaryConstraint =
                            helper.createExplicitListConstraint(subsidiaryNames);
                    CellRangeAddressList subsidiaryRange =
                            new CellRangeAddressList(3, 5000, 3, 3);
                    DataValidation subsidiaryValidation =
                            helper.createValidation(subsidiaryConstraint, subsidiaryRange);
                    subsidiaryValidation.setShowErrorBox(true);
                    sheet.addValidationData(subsidiaryValidation);
                }
            }

            // Currency dropdown (Column 4)
            if (!currencies.isEmpty()) {
                String[] currencyNames = currencies.stream()
                        .filter(c -> c.getStatus() != null && c.getStatus())
                        .map(Currency::getCurrencyName)
                        .toArray(String[]::new);

                if (currencyNames.length > 0) {
                    DataValidationConstraint currencyConstraint =
                            helper.createExplicitListConstraint(currencyNames);
                    CellRangeAddressList currencyRange =
                            new CellRangeAddressList(3, 5000, 4, 4);
                    DataValidation currencyValidation =
                            helper.createValidation(currencyConstraint, currencyRange);
                    currencyValidation.setShowErrorBox(true);
                    sheet.addValidationData(currencyValidation);
                }
            }

            // ModuleType dropdown (Column 5)
            if (!moduleTypes.isEmpty()) {
                String[] moduleNames = moduleTypes.stream()
                        .filter(m -> m.getStatus() != null && m.getStatus())
                        .map(ModuleType::getModuleName)
                        .toArray(String[]::new);

                if (moduleNames.length > 0) {
                    DataValidationConstraint moduleConstraint =
                            helper.createExplicitListConstraint(moduleNames);
                    CellRangeAddressList moduleRange =
                            new CellRangeAddressList(3, 5000, 5, 5);
                    DataValidation moduleValidation =
                            helper.createValidation(moduleConstraint, moduleRange);
                    moduleValidation.setShowErrorBox(true);
                    sheet.addValidationData(moduleValidation);
                }
            }

            /* ================================
             * ENUM DROPDOWNS
             * ================================ */

            // ProcessType dropdown (Column 6)
            String[] processTypes = Arrays.stream(ProcessType.values())
                    .map(Enum::name)
                    .toArray(String[]::new);

            DataValidationConstraint processConstraint =
                    helper.createExplicitListConstraint(processTypes);
            CellRangeAddressList processRange =
                    new CellRangeAddressList(3, 5000, 6, 6);
            DataValidation processValidation =
                    helper.createValidation(processConstraint, processRange);
            sheet.addValidationData(processValidation);

            // ReconType dropdown (Column 7)
            String[] reconTypes = Arrays.stream(ReconType.values())
                    .map(Enum::name)
                    .toArray(String[]::new);

            DataValidationConstraint reconConstraint =
                    helper.createExplicitListConstraint(reconTypes);
            CellRangeAddressList reconRange =
                    new CellRangeAddressList(3, 5000, 7, 7);
            DataValidation reconValidation =
                    helper.createValidation(reconConstraint, reconRange);
            sheet.addValidationData(reconValidation);

            /* ================================
             * BOOLEAN DROPDOWNS
             * ================================ */

            String[] booleanValues = {"true", "false"};
            DataValidationConstraint booleanConstraint =
                    helper.createExplicitListConstraint(booleanValues);

            // Columns with Boolean values
            int[] booleanColumns = {8, 9, 10, 13};

            for (int col : booleanColumns) {
                CellRangeAddressList boolRange =
                        new CellRangeAddressList(3, 5000, col, col);
                DataValidation boolValidation =
                        helper.createValidation(booleanConstraint, boolRange);
                boolValidation.setShowErrorBox(true);
                sheet.addValidationData(boolValidation);
            }

            // ============================
            // RETURN FILE
            // ============================
            workbook.write(out);
            return new ByteArrayResource(out.toByteArray());

        } catch (IOException e) {
            throw new RuntimeException("Failed to create template file", e);
        }
    }


    @Override
    public ExcelImportResponse importGlMaintenance(MultipartFile file) {
        ExcelImportResponse response = new ExcelImportResponse();
        List<GlMaintenanceDTO> validRecords = new ArrayList<>();

        // Fetch lookup data once for all rows
        Map<String, Long> subsidiaryMap = subsidiaryRepository.findAll().stream()
                .collect(Collectors.toMap(Subsidiary::getSubsidiaryName, Subsidiary::getId));
        
        Map<String, Long> currencyMap = currencyRepository.findAll().stream()
                .collect(Collectors.toMap(Currency::getCurrencyName, Currency::getId));
        
        Map<String, Long> moduleTypeMap = moduleTypeRepository.findAll().stream()
                .collect(Collectors.toMap(ModuleType::getModuleName, ModuleType::getId));

        try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
            Sheet sheet = workbook.getSheetAt(0);

            // Validate template headers
            Row headerRow = sheet.getRow(0);
            if (headerRow == null || !validateHeaders(headerRow)) {
                throw new InvalidTemplateException(
                        "Invalid template format. Please download the correct template first."
                );
            }

            int totalRows = sheet.getLastRowNum();
            response.setTotalRecords(totalRows - 2); // Exclude header and instruction rows

            // Start from row 3 (skip header, instruction, and sample rows)
            for (int i = 2; i <= totalRows; i++) {
                Row row = sheet.getRow(i);
                if (row == null || isEmptyRow(row)) {
                    continue;
                }

                try {
                    GlMaintenanceDTO dto = parseRowToDTO(row, subsidiaryMap, currencyMap, moduleTypeMap);
                    validRecords.add(dto);
                } catch (Exception e) {
                    response.getErrors().add("Row " + (i + 1) + ": " + e.getMessage());
                    response.setFailedRecords(response.getFailedRecords() + 1);
                }
            }

            // Save valid records
            for (GlMaintenanceDTO dto : validRecords) {
                try {
                    glMaintenanceService.createGlMaintenance(dto);
                    response.setSuccessfulRecords(response.getSuccessfulRecords() + 1);
                } catch (Exception e) {
                    response.getErrors().add("Failed to save record for GL Number " + 
                            dto.getGlNumber() + ": " + e.getMessage());
                    response.setFailedRecords(response.getFailedRecords() + 1);
                }
            }

            response.setMessage(String.format(
                    "Import completed. Success: %d, Failed: %d",
                    response.getSuccessfulRecords(),
                    response.getFailedRecords()
            ));

        } catch (IOException e) {
            throw new RuntimeException("Failed to read Excel file: " + e.getMessage(), e);
        }

        return response;
    }

    private boolean validateHeaders(Row headerRow) {
        if (headerRow.getLastCellNum() != TEMPLATE_HEADERS.size()) {
            return false;
        }

        for (int i = 0; i < TEMPLATE_HEADERS.size(); i++) {
            Cell cell = headerRow.getCell(i);
            if (cell == null || !TEMPLATE_HEADERS.get(i).equals(cell.getStringCellValue())) {
                return false;
            }
        }
        return true;
    }

    private boolean isEmptyRow(Row row) {
        for (int i = 0; i < row.getLastCellNum(); i++) {
            Cell cell = row.getCell(i);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                return false;
            }
        }
        return true;
    }

    private GlMaintenanceDTO parseRowToDTO(Row row, Map<String, Long> subsidiaryMap, Map<String, Long> currencyMap, Map<String, Long> moduleTypeMap) {
        GlMaintenanceDTO dto = new GlMaintenanceDTO();

        try {
            dto.setGlName(getCellValueAsString(row.getCell(0)));
            dto.setGlNumber(getCellValueAsString(row.getCell(1)));
            dto.setStatementAccountNumber(getCellValueAsString(row.getCell(2)));
            
            // Lookup IDs from names
            String subsidiaryName = getCellValueAsString(row.getCell(3));
            if (subsidiaryName == null || !subsidiaryMap.containsKey(subsidiaryName)) {
                throw new RuntimeException("Invalid Subsidiary: " + subsidiaryName);
            }
            dto.setSubsidiaryId(subsidiaryMap.get(subsidiaryName));
            
            String currencyName = getCellValueAsString(row.getCell(4));
            if (currencyName == null || !currencyMap.containsKey(currencyName)) {
                throw new RuntimeException("Invalid Currency: " + currencyName);
            }
            dto.setCurrencyId(currencyMap.get(currencyName));
            
            String moduleName = getCellValueAsString(row.getCell(5));
            if (moduleName == null || !moduleTypeMap.containsKey(moduleName)) {
                throw new RuntimeException("Invalid Module Type: " + moduleName);
            }
            dto.setModuleTypeId(moduleTypeMap.get(moduleName));
            
            String processTypeStr = getCellValueAsString(row.getCell(6));
            dto.setProcessType(ProcessType.valueOf(processTypeStr.toUpperCase()));

            String reconTypeStr = getCellValueAsString(row.getCell(7));
            dto.setReconType(ReconType.valueOf(reconTypeStr.toUpperCase()));
            
            dto.setVarianceCheck(getCellValueAsBoolean(row.getCell(8)));
            dto.setAutoPosting(getCellValueAsBoolean(row.getCell(9)));
            dto.setPostingFile(getCellValueAsBoolean(row.getCell(10)));
            dto.setTolerance(BigDecimal.valueOf(getCellValueAsInteger(row.getCell(11))));
            dto.setAccessFee(getCellValueAsInteger(row.getCell(12)));
            dto.setStatus(getCellValueAsBoolean(row.getCell(13)));

        } catch (IllegalArgumentException e) {
            throw new RuntimeException("Invalid enum value: " + e.getMessage());
        } catch (Exception e) {
            throw new RuntimeException("Error parsing row data: " + e.getMessage());
        }

        return dto;
    }

    private String getCellValueAsString(Cell cell) {
        if (cell == null) return null;
        
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue().trim();
            case NUMERIC:
                return String.valueOf((long) cell.getNumericCellValue());
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return null;
        }
    }

    private Long getCellValueAsLong(Cell cell) {
        if (cell == null) return null;
        
        if (cell.getCellType() == CellType.NUMERIC) {
            return (long) cell.getNumericCellValue();
        } else if (cell.getCellType() == CellType.STRING) {
            return Long.parseLong(cell.getStringCellValue());
        }
        return null;
    }

    private Integer getCellValueAsInteger(Cell cell) {
        if (cell == null) return 0;
        
        if (cell.getCellType() == CellType.NUMERIC) {
            return (int) cell.getNumericCellValue();
        } else if (cell.getCellType() == CellType.STRING) {
            return Integer.parseInt(cell.getStringCellValue());
        }
        return 0;
    }

    private Boolean getCellValueAsBoolean(Cell cell) {
        if (cell == null) return false;
        
        if (cell.getCellType() == CellType.BOOLEAN) {
            return cell.getBooleanCellValue();
        } else if (cell.getCellType() == CellType.STRING) {
            return Boolean.parseBoolean(cell.getStringCellValue());
        }
        return false;
    }
}