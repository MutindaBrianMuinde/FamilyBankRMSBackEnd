package co.ke.emtechhousee.emtr.settlements.configurations.branches;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import co.ke.emtechhousee.emtr.exceptions.custom.MakerCheckerFailException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.dto.BranchResponse;
import co.ke.emtechhousee.emtr.settlements.configurations.branches.mapper.BranchMapper;
import lombok.extern.slf4j.Slf4j;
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
    public BranchResponse create(BranchRequest request) {
        validateReferenceIds(request.getModuleTypeId(), request.getSubsidiaryId());
        validateSpecialRate(request);

        if (branchRepository.existsByLegacyCodeIgnoreCaseAndSubsidiaryIdAndModuleTypeIdAndCurrency(request.getLegacyCode(), request.getSubsidiaryId(), request.getModuleTypeId(), request.getCurrency())) {
            throw new DuplicateKeyException("Branch with code " + request.getBranchCode() + " already exists");
        }

        Branch branch = branchMapper.toEntity(request);
        branch.setStatus("PENDING");
        branch.setCreatedBy(getCurrentUser());
        branch.setCreatedDate(LocalDateTime.now());

        return branchMapper.toObject(branchRepository.save(branch));
    }

    @Transactional
    public BranchResponse update(Long id, BranchRequest request) {
        Branch existing = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));

        validateReferenceIds(request.getModuleTypeId(), request.getSubsidiaryId());
        validateSpecialRate(request);

        if (branchRepository.existsByBranchCodeIgnoreCaseAndIdNot(request.getBranchCode(), id)) {
            throw new DuplicateKeyException("Branch with code " + request.getBranchCode() + " already exists");
        }

        branchMapper.updateEntity(existing, request);
        existing.setStatus("PENDING");
        existing.setVerifiedBy(null);
        existing.setVerifiedDate(null);
        existing.setUpdatedBy(getCurrentUser());
        existing.setUpdatedDate(LocalDateTime.now());

        return branchMapper.toObject(branchRepository.save(existing));
    }

    @Transactional(readOnly = true)
    public BranchResponse findById(Long id) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));
        return branchMapper.toObject(branch);
    }

    @Transactional(readOnly = true)
    public List<BranchResponse> findAll(String keyword) {
        List<Branch> branches = (keyword == null || keyword.isBlank())
                ? branchRepository.findAll()
                : branchRepository.search(keyword.trim());

        return branchMapper.toObjectList(branches);
    }

    @Transactional
    public BranchResponse verify(Long id) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));

        String currentUser = getCurrentUser();
        if (currentUser.equalsIgnoreCase(branch.getCreatedBy())) {
            throw new MakerCheckerFailException();
        }

        branch.setStatus("VERIFIED");
        branch.setVerifiedBy(currentUser);
        branch.setVerifiedDate(LocalDateTime.now());
        branch.setUpdatedBy(currentUser);
        branch.setUpdatedDate(LocalDateTime.now());

        return branchMapper.toObject(branchRepository.save(branch));
    }

    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    private void validateReferenceIds(Long moduleTypeId, Long subsidiaryId) {
        moduleTypeRepo.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceValidationException("Invalid module type id"));
        subsidiaryConfigRepo.findById(subsidiaryId)
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
    }

    private void validateSpecialRate(BranchRequest request) {
        if ("Y".equalsIgnoreCase(request.getIsSpecialRate())
                && (request.getSpecialRateCode() == null || request.getSpecialRateCode().isBlank())) {
            throw new ResourceValidationException("Special rate code is required when isSpecialRate is Y");
        }
    }

}
