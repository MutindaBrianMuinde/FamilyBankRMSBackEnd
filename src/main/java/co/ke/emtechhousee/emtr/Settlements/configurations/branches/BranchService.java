package co.ke.emtechhousee.emtr.Settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.mapper.BranchMapper;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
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

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
public class BranchService {

    private final BranchRepository branchRepository;
    private final BranchMapper branchMapper;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;

    public BranchService(BranchRepository branchRepository,
                         BranchMapper branchMapper,
                         SubsidiaryConfigRepo subsidiaryConfigRepo,
                         ModuleTypeRepo moduleTypeRepo) {
        this.branchRepository = branchRepository;
        this.branchMapper = branchMapper;
        this.subsidiaryConfigRepo = subsidiaryConfigRepo;
        this.moduleTypeRepo = moduleTypeRepo;
    }

    @Transactional
    public ApiResponse<BranchResponse> create(BranchRequest request) {
        validateSpecialRate(request);

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(request.getSubsidiaryId())
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
        ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                .orElseThrow(() -> new ResourceValidationException("Invalid module type id"));

        if (request.getType() == BranchType.PARTICIPANT &&
                (request.getLegacyCode() == null || request.getLegacyCode().isBlank())) {
            request.setLegacyCode(request.getBranchCode());
        }

        if (branchRepository.existsByLegacyCodeIgnoreCaseAndSubsidiary_IdAndModuleType_IdAndCurrency(
                request.getLegacyCode(), request.getSubsidiaryId(), request.getModuleTypeId(), request.getCurrency())) {
            throw new DuplicateKeyException("Branch with legacy code " + request.getLegacyCode() + " already exists for this subsidiary, module type and currency");
        }

        Branch branch = branchMapper.toEntity(request, subsidiary, moduleType);
        branch.setStatus("PENDING");
        branch.setCreatedBy(getCurrentUser());
        branch.setCreatedDate(LocalDateTime.now());

        BranchResponse response = branchMapper.toObject(branchRepository.save(branch));
        return ResponseBuilder.success(response, "Branch created successfully");
    }

    @Transactional
    public ApiResponse<BranchResponse> update(Long id, BranchRequest request) {
        Branch existing = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));

        validateSpecialRate(request);

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(request.getSubsidiaryId())
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
        ModuleType moduleType = moduleTypeRepo.findById(request.getModuleTypeId())
                .orElseThrow(() -> new ResourceValidationException("Invalid module type id"));

        if (request.getType() == BranchType.PARTICIPANT &&
                (request.getLegacyCode() == null || request.getLegacyCode().isBlank())) {
            request.setLegacyCode(request.getBranchCode());
        }

        log.info("branch code {} id {}", request.getBranchCode(), id);

        if (branchRepository.existsByBranchCodeIgnoreCaseAndModuleTypeAndIdNot(request.getBranchCode(), moduleType, id)) {
            throw new DuplicateKeyException("Branch with code " + request.getBranchCode() + " already exists");
        }

        branchMapper.updateEntity(existing, request, subsidiary, moduleType);
        existing.setStatus("PENDING");
        existing.setVerifiedBy(null);
        existing.setVerifiedDate(null);
        existing.setUpdatedBy(getCurrentUser());
        existing.setUpdatedDate(LocalDateTime.now());

        BranchResponse response = branchMapper.toObject(branchRepository.save(existing));
        return ResponseBuilder.success(response, "Branch updated successfully");
    }

    @Transactional(readOnly = true)
    public ApiResponse<BranchResponse> findById(Long id) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));
        BranchResponse response = branchMapper.toObject(branch);
        return ResponseBuilder.success(response, "Branch found");
    }

    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<BranchResponse>> fetchBranches(int page, int size, String sortBy, String direction, String status, String searchValue, Long moduleTypeId, Long subsidiaryId, BranchType branchType) {
        String validatedSortBy = (sortBy == null || sortBy.isBlank()) ? "id" : sortBy;
        String validatedDirection = (direction == null || direction.isBlank()) ? "desc" : direction;
        
        Sort sort = validatedDirection.equalsIgnoreCase("desc") 
            ? Sort.by(validatedSortBy).descending() 
            : Sort.by(validatedSortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);

        String sanitizedSearchValue = (searchValue == null || searchValue.isBlank()) ? null : searchValue.trim();
        Page<Branch> branchPage = branchRepository.fetchBranches(
            moduleTypeId, 
            subsidiaryId, 
            status, 
            sanitizedSearchValue,
            branchType,
            pageable
        );

        List<BranchResponse> list = branchMapper.toObjectList(branchPage.getContent());
        String message = list.isEmpty() ? "No branches found." : "Branches fetched successfully.";
        return ResponseBuilder.paged(list, branchPage.getNumber(), branchPage.getTotalElements(), branchPage.getTotalPages(), message);
    }

    @Transactional
    public ApiResponse<BranchResponse> verify(Long id, String action) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));

        String normalizedAction = action.trim().toUpperCase();
        if (!normalizedAction.equals("VERIFIED") && !normalizedAction.equals("REJECTED")) {
            throw new ResourceValidationException("Action must be either VERIFIED or REJECTED");
        }

        if (!"PENDING".equalsIgnoreCase(branch.getStatus())) {
            throw new ResourceValidationException("Branch can only be verified or rejected when in PENDING status");
        }

        String currentUser = getCurrentUser();
        if (currentUser.equalsIgnoreCase(branch.getCreatedBy())) {
            throw new MakerCheckerFailException();
        }

        branch.setStatus(normalizedAction);
        branch.setVerifiedBy(currentUser);
        branch.setVerifiedDate(LocalDateTime.now());
        branch.setUpdatedBy(currentUser);
        branch.setUpdatedDate(LocalDateTime.now());

        String message = normalizedAction.equals("VERIFIED") ? "Branch verified successfully" : "Branch rejected successfully";
        BranchResponse response = branchMapper.toObject(branchRepository.save(branch));
        return ResponseBuilder.success(response, message);
    }

    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private void validateSpecialRate(BranchRequest request) {
        if ("Y".equalsIgnoreCase(request.getIsSpecialRate()) && request.getType() != BranchType.PARTICIPANT
                && (request.getSpecialRateCode() == null || request.getSpecialRateCode().isBlank())) {
            throw new ResourceValidationException("Special rate code is required when isSpecialRate is Y");
        }
    }

}
