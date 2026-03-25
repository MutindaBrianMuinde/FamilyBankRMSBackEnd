package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RateMaintenanceRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RateMaintenanceResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RmRangesRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.mapper.RateMaintenanceMapper;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.MakerCheckerFailException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
public class RateMaintenanceService {

    private final RateMaintenanceRepository rateMaintenanceRepository;
    private final RateMaintenanceMapper rateMaintenanceMapper;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;

    public RateMaintenanceService(RateMaintenanceRepository rateMaintenanceRepository,
                                  RateMaintenanceMapper rateMaintenanceMapper,
                                  SubsidiaryConfigRepo subsidiaryConfigRepo,
                                  ModuleTypeRepo moduleTypeRepo) {
        this.rateMaintenanceRepository = rateMaintenanceRepository;
        this.rateMaintenanceMapper = rateMaintenanceMapper;
        this.subsidiaryConfigRepo = subsidiaryConfigRepo;
        this.moduleTypeRepo = moduleTypeRepo;
    }

    @Transactional
    public ApiResponse<RateMaintenanceResponse> create(RateMaintenanceRequest request) {
        validateRanges(request);

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(request.getSubsidiaryId())
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
        ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                .orElseThrow(() -> new ResourceValidationException("Invalid module type id"));

        if (rateMaintenanceRepository.existsByRateCodeIgnoreCaseAndSubsidiary_IdAndModuleType_Id(
                request.getRateCode(), request.getSubsidiaryId(), request.getModuleTypeId())) {
            throw new DuplicateKeyException("Rate maintenance with code " + request.getRateCode() + 
                    " already exists for this subsidiary and module type");
        }

        RateMaintenance rateMaintenance = rateMaintenanceMapper.toEntity(request, subsidiary, moduleType);
        rateMaintenance.setStatus("PENDING");
        rateMaintenance.setCreatedBy(getCurrentUser());
        rateMaintenance.setCreatedDate(LocalDateTime.now());

        RateMaintenanceResponse response = rateMaintenanceMapper.toObject(rateMaintenanceRepository.save(rateMaintenance));
        return ResponseBuilder.success(response, "Rate maintenance created successfully");
    }

    @Transactional
    public ApiResponse<RateMaintenanceResponse> update(Long id, RateMaintenanceRequest request) {
        RateMaintenance existing = rateMaintenanceRepository.findByIdWithRanges(id);
        if (existing == null) {
            throw new ResourceNotFoundException("Rate maintenance not found");
        }

        validateRanges(request);

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(request.getSubsidiaryId())
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
        ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                .orElseThrow(() -> new ResourceValidationException("Invalid module type id"));

        if (rateMaintenanceRepository.existsByRateCodeIgnoreCaseAndSubsidiary_IdAndModuleType_IdAndIdNot(
                request.getRateCode(), request.getSubsidiaryId(), request.getModuleTypeId(), id)) {
            throw new DuplicateKeyException("Rate maintenance with code " + request.getRateCode() + 
                    " already exists for this subsidiary and module type");
        }

        rateMaintenanceMapper.updateEntity(existing, request, subsidiary, moduleType);
        existing.setStatus("PENDING");
        existing.setVerifiedBy(null);
        existing.setVerifiedDate(null);
        existing.setUpdatedBy(getCurrentUser());
        existing.setUpdatedDate(LocalDateTime.now());

        RateMaintenanceResponse response = rateMaintenanceMapper.toObject(rateMaintenanceRepository.save(existing));
        return ResponseBuilder.success(response, "Rate maintenance updated successfully");
    }

    @Transactional(readOnly = true)
    public ApiResponse<RateMaintenanceResponse> findById(Long id) {
        RateMaintenance rateMaintenance = rateMaintenanceRepository.findByIdWithRanges(id);
        if (rateMaintenance == null) {
            throw new ResourceNotFoundException("Rate maintenance not found");
        }
        RateMaintenanceResponse response = rateMaintenanceMapper.toObject(rateMaintenance);
        return ResponseBuilder.success(response, "Rate maintenance found");
    }

    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<RateMaintenanceResponse>> fetchRateMaintenances(
            int page, int size, String sortBy, String direction, 
            String status, String searchValue, Long moduleTypeId, Long subsidiaryId, RangeType rangeType) {
        
        String validatedSortBy = (sortBy == null || sortBy.isBlank()) ? "id" : sortBy;
        String validatedDirection = (direction == null || direction.isBlank()) ? "desc" : direction;
        
        Sort sort = validatedDirection.equalsIgnoreCase("desc") 
            ? Sort.by(validatedSortBy).descending() 
            : Sort.by(validatedSortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);

        String sanitizedSearchValue = (searchValue == null || searchValue.isBlank()) ? null : searchValue.trim();
        Page<RateMaintenance> rateMaintenancePage = rateMaintenanceRepository.fetchRateMaintenances(
            moduleTypeId, 
            subsidiaryId, 
            status,
            rangeType,
            sanitizedSearchValue, 
            pageable
        );

        List<RateMaintenanceResponse> list = rateMaintenanceMapper.toObjectList(rateMaintenancePage.getContent());
        String message = list.isEmpty() ? "No rate maintenances found." : "Rate maintenances fetched successfully.";
        return ResponseBuilder.paged(list, rateMaintenancePage.getNumber(), rateMaintenancePage.getTotalElements(), 
                rateMaintenancePage.getTotalPages(), message);
    }

    @Transactional
    public ApiResponse<RateMaintenanceResponse> verify(Long id) {
        RateMaintenance rateMaintenance = rateMaintenanceRepository.findByIdWithRanges(id);
        if (rateMaintenance == null) {
            throw new ResourceNotFoundException("Rate maintenance not found");
        }

        String currentUser = getCurrentUser();
        if (currentUser.equalsIgnoreCase(rateMaintenance.getCreatedBy())) {
            throw new MakerCheckerFailException();
        }

        rateMaintenance.setStatus("VERIFIED");
        rateMaintenance.setVerifiedBy(currentUser);
        rateMaintenance.setVerifiedDate(LocalDateTime.now());
        rateMaintenance.setUpdatedBy(currentUser);
        rateMaintenance.setUpdatedDate(LocalDateTime.now());

        RateMaintenanceResponse response = rateMaintenanceMapper.toObject(rateMaintenanceRepository.save(rateMaintenance));
        return ResponseBuilder.success(response, "Rate maintenance verified successfully");
    }

    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private void validateRanges(RateMaintenanceRequest request) {
        if (request.getRanges() == null || request.getRanges().isEmpty()) {
            throw new ResourceValidationException("At least one range is required");
        }

        for (RmRangesRequest range : request.getRanges()) {
            if (range.getLowerLimit().compareTo(range.getUpperLimit()) > 0) {
                throw new ResourceValidationException("Lower limit cannot be greater than upper limit");
            }

            if (request.getRangeType() == RangeType.PERCENTAGE) {
                validatePercentageRange(range);
            } else if (request.getRangeType() == RangeType.FIXED_VALUE) {
                validateFixedValueRange(range);
            }
        }
    }

    private void validatePercentageRange(RmRangesRequest range) {
        if (range.getBankShare() == null || range.getAgentShare() == null) {
            throw new ResourceValidationException("Bank share and agent share are required for percentage type");
        }
        
        BigDecimal totalShare = range.getBankShare().add(range.getAgentShare());
        if (totalShare.compareTo(BigDecimal.valueOf(100)) != 0) {
            throw new ResourceValidationException("Bank share and agent share must sum to 100%");
        }
    }

    private void validateFixedValueRange(RmRangesRequest range) {
        if (range.getFixedShare() == null) {
            throw new ResourceValidationException("Fixed share is required for fixed value type");
        }
    }
}
