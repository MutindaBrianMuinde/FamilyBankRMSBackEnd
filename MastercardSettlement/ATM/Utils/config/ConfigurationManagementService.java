package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Configuration Management Service - now uses only 3 tables:
 * 1. mc_country_config
 * 2. mc_report_line_config (consolidated with queries)
 * 3. mc_calculation_config
 */
@Service
@Slf4j
public class ConfigurationManagementService {

    @Autowired
    private CountryRepository countryRepository;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    @Autowired
    private CalculationConfigRepository calculationConfigRepository;

    // ===== COUNTRY OPERATIONS =====

    public EntityResponse<?> createCountry(Country country) {
        EntityResponse<Country> response = new EntityResponse<>();
        try {
            if (countryRepository.findByCode(country.getCode()).isPresent()) {
                response.setStatusCode(HttpStatus.CONFLICT.value());
                response.setMessage("Country with code " + country.getCode() + " already exists");
                return response;
            }
            Country saved = countryRepository.save(country);
            response.setStatusCode(HttpStatus.CREATED.value());
            response.setEntity(saved);
            response.setMessage("Country created successfully");
        } catch (Exception e) {
            log.error("Error creating country: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error creating country: " + e.getMessage());
        }
        return response;
    }

    public EntityResponse<?> getAllCountries() {
        EntityResponse<List<Country>> response = new EntityResponse<>();
        try {
            List<Country> countries = countryRepository.findByActiveTrueOrderByName();
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(countries);
            response.setMessage("Countries retrieved successfully");
        } catch (Exception e) {
            log.error("Error fetching countries: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error fetching countries");
        }
        return response;
    }

    // ===== REPORT LINE OPERATIONS (includes queries now) =====

    public EntityResponse<?> createReportLine(ReportLineConfig config) {
        EntityResponse<ReportLineConfig> response = new EntityResponse<>();
        try {
            if (reportLineConfigRepository.findByLineCode(config.getLineCode()).isPresent()) {
                response.setStatusCode(HttpStatus.CONFLICT.value());
                response.setMessage("Report line with code " + config.getLineCode() + " already exists");
                return response;
            }
            ReportLineConfig saved = reportLineConfigRepository.save(config);
            response.setStatusCode(HttpStatus.CREATED.value());
            response.setEntity(saved);
            response.setMessage("Report line created successfully");
        } catch (Exception e) {
            log.error("Error creating report line: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error creating report line: " + e.getMessage());
        }
        return response;
    }

    public EntityResponse<?> getAllReportLines() {
        EntityResponse<List<ReportLineConfig>> response = new EntityResponse<>();
        try {
            List<ReportLineConfig> lines = reportLineConfigRepository.findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(lines);
            response.setMessage("Report lines retrieved successfully");
        } catch (Exception e) {
            log.error("Error fetching report lines: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error fetching report lines");
        }
        return response;
    }

    public EntityResponse<?> getReportLinesByCountry(String countryCode) {
        EntityResponse<List<ReportLineConfig>> response = new EntityResponse<>();
        try {
            // Country code is used as group name in report lines
            List<ReportLineConfig> lines = reportLineConfigRepository.findByGroupNameAndActiveTrueOrderByDisplayOrder(countryCode);
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(lines);
            response.setMessage("Report lines retrieved successfully");
        } catch (Exception e) {
            log.error("Error fetching report lines: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error fetching report lines");
        }
        return response;
    }

    public EntityResponse<?> getReportLinesByGroupName(String groupName) {
        EntityResponse<List<ReportLineConfig>> response = new EntityResponse<>();
        try {
            List<ReportLineConfig> lines = reportLineConfigRepository.findByGroupNameAndActiveTrueOrderByDisplayOrder(groupName);
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(lines);
            response.setMessage("Report lines retrieved successfully");
        } catch (Exception e) {
            log.error("Error fetching report lines by group: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error fetching report lines");
        }
        return response;
    }

    public EntityResponse<?> updateReportLine(Long id, ReportLineConfig config) {
        EntityResponse<ReportLineConfig> response = new EntityResponse<>();
        try {
            Optional<ReportLineConfig> existing = reportLineConfigRepository.findById(id);
            if (existing.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("Report line not found with id: " + id);
                return response;
            }
            config.setId(id);
            ReportLineConfig saved = reportLineConfigRepository.save(config);
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(saved);
            response.setMessage("Report line updated successfully");
        } catch (Exception e) {
            log.error("Error updating report line: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error updating report line: " + e.getMessage());
        }
        return response;
    }

    // ===== CALCULATION OPERATIONS =====

    public EntityResponse<?> createCalculation(CalculationConfig config) {
        EntityResponse<CalculationConfig> response = new EntityResponse<>();
        try {
            if (calculationConfigRepository.findByCalculationKey(config.getCalculationKey()).isPresent()) {
                response.setStatusCode(HttpStatus.CONFLICT.value());
                response.setMessage("Calculation with key " + config.getCalculationKey() + " already exists");
                return response;
            }
            CalculationConfig saved = calculationConfigRepository.save(config);
            response.setStatusCode(HttpStatus.CREATED.value());
            response.setEntity(saved);
            response.setMessage("Calculation created successfully");
        } catch (Exception e) {
            log.error("Error creating calculation: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error creating calculation: " + e.getMessage());
        }
        return response;
    }

    public EntityResponse<?> getAllCalculations() {
        EntityResponse<List<CalculationConfig>> response = new EntityResponse<>();
        try {
            List<CalculationConfig> calculations = calculationConfigRepository.findByActiveTrue();
            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(calculations);
            response.setMessage("Calculations retrieved successfully");
        } catch (Exception e) {
            log.error("Error fetching calculations: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error fetching calculations");
        }
        return response;
    }

    @Transactional
    public EntityResponse<?> deleteCountry(String code) {
        EntityResponse<Void> response = new EntityResponse<>();
        try {
            Optional<Country> country = countryRepository.findByCode(code);
            if (country.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("Country not found");
                return response;
            }
            countryRepository.delete(country.get());
            response.setStatusCode(HttpStatus.OK.value());
            response.setMessage("Country deleted successfully");
        } catch (Exception e) {
            log.error("Error deleting country: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error deleting country");
        }
        return response;
    }

    @Transactional
    public EntityResponse<?> deleteReportLine(Long id) {
        EntityResponse<Void> response = new EntityResponse<>();
        try {
            Optional<ReportLineConfig> line = reportLineConfigRepository.findById(id);
            if (line.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("Report line not found");
                return response;
            }
            reportLineConfigRepository.delete(line.get());
            response.setStatusCode(HttpStatus.OK.value());
            response.setMessage("Report line deleted successfully");
        } catch (Exception e) {
            log.error("Error deleting report line: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error deleting report line");
        }
        return response;
    }

    @Transactional
    public EntityResponse<?> deleteCalculation(Long id) {
        EntityResponse<Void> response = new EntityResponse<>();
        try {
            Optional<CalculationConfig> calc = calculationConfigRepository.findById(id);
            if (calc.isEmpty()) {
                response.setStatusCode(HttpStatus.NOT_FOUND.value());
                response.setMessage("Calculation not found");
                return response;
            }
            calculationConfigRepository.delete(calc.get());
            response.setStatusCode(HttpStatus.OK.value());
            response.setMessage("Calculation deleted successfully");
        } catch (Exception e) {
            log.error("Error deleting calculation: {}", e.getMessage());
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error deleting calculation");
        }
        return response;
    }
}
