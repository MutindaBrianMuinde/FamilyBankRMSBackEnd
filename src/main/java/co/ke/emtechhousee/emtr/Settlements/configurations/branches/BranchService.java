package co.ke.emtechhousee.emtr.Settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.mapper.BranchMapper;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
public class BranchService {

    private final BranchRepository branchRepository;
    private final BranchMapper branchMapper;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final AuditTrailProvider audit;

    public BranchService(BranchRepository branchRepository,
                         BranchMapper branchMapper,
                         SubsidiaryConfigRepo subsidiaryConfigRepo,
                         ModuleTypeRepo moduleTypeRepo,
                         AuditTrailProvider audit) {
        this.branchRepository = branchRepository;
        this.branchMapper = branchMapper;
        this.subsidiaryConfigRepo = subsidiaryConfigRepo;
        this.moduleTypeRepo = moduleTypeRepo;
        this.audit = audit;
    }

    @Transactional
    public ApiResponse<BranchResponse> create(BranchRequest request) {
        validateSpecialRate(request);

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(request.getSubsidiaryId())
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
        List<ModuleType> moduleTypes = resolveModuleTypes(request);

        if (request.getType() == BranchType.PARTICIPANT &&
                (request.getLegacyCode() == null || request.getLegacyCode().isBlank())) {
            request.setLegacyCode(request.getBranchCode());
        }

        if (Boolean.TRUE.equals(request.getIsHeadOffice())) {
            validateHeadOfficeAvailability(moduleTypes, null);
        }

        validateLegacyCodeAvailability(request, moduleTypes);
        validateBranchCodeAvailability(request.getBranchCode(), moduleTypes, null);

        Branch branch = branchMapper.toEntity(request, subsidiary, moduleTypes);
        branch.setStatus("PENDING");
        branch.setCreatedBy(getCurrentUser());
        branch.setCreatedDate(LocalDateTime.now());

        BranchResponse response = branchMapper.toObject(branchRepository.save(branch));
        Map<String, Object> createMeta = new HashMap<>();
        createMeta.put("name", String.valueOf(branch.getName()));
        createMeta.put("branchCode", String.valueOf(branch.getBranchCode()));
        createMeta.put("legacyCode", String.valueOf(branch.getLegacyCode()));
        createMeta.put("terminalId", String.valueOf(branch.getTerminalId()));
        createMeta.put("settlementAccount", String.valueOf(branch.getSettlementAccount()));
        createMeta.put("commissionAccount", String.valueOf(branch.getCommissionAccount()));
        createMeta.put("fxgainAccount", String.valueOf(branch.getFxgainAccount()));
        createMeta.put("sharedAccount", String.valueOf(branch.getSharedAccount()));
        createMeta.put("currency", String.valueOf(branch.getCurrency()));
        createMeta.put("modules", moduleTypes.stream().map(ModuleType::getModuleName).toList());
        createMeta.put("isSpecialRate", String.valueOf(branch.getIsSpecialRate()));
        createMeta.put("specialRateCode", String.valueOf(branch.getSpecialRateCode()));
        createMeta.put("isHeadOffice", String.valueOf(branch.getIsHeadOffice()));
        audit.log("Branch Configuration", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                createMeta, "Branch '" + branch.getName() + "' (code: " + branch.getBranchCode() + ") created by " + getCurrentUser());
        return ResponseBuilder.success(response, "Branch created successfully");
    }

    @Transactional
    public ApiResponse<BranchResponse> update(Long id, BranchRequest request) {
        Branch existing = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));

        validateSpecialRate(request);

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(request.getSubsidiaryId())
                .orElseThrow(() -> new ResourceValidationException("Invalid subsidiary id"));
        List<ModuleType> moduleTypes = resolveModuleTypes(request);

        if (request.getType() == BranchType.PARTICIPANT &&
                (request.getLegacyCode() == null || request.getLegacyCode().isBlank())) {
            request.setLegacyCode(request.getBranchCode());
        }

        if (Boolean.TRUE.equals(request.getIsHeadOffice())) {
            validateHeadOfficeAvailability(moduleTypes, id);
        }

        validateBranchCodeAvailability(request.getBranchCode(), moduleTypes, id);

        // Snapshot state BEFORE mutation so audit captures true before/after diff
        Map<String, String> before = new HashMap<>();
        before.put("name", String.valueOf(existing.getName()));
        before.put("branchCode", String.valueOf(existing.getBranchCode()));
        before.put("legacyCode", String.valueOf(existing.getLegacyCode()));
        before.put("terminalId", String.valueOf(existing.getTerminalId()));
        before.put("settlementAccount", String.valueOf(existing.getSettlementAccount()));
        before.put("commissionAccount", String.valueOf(existing.getCommissionAccount()));
        before.put("fxgainAccount", String.valueOf(existing.getFxgainAccount()));
        before.put("sharedAccount", String.valueOf(existing.getSharedAccount()));
        before.put("currency", String.valueOf(existing.getCurrency()));
        before.put("isSpecialRate", String.valueOf(existing.getIsSpecialRate()));
        before.put("specialRateCode", String.valueOf(existing.getSpecialRateCode()));
        before.put("isHeadOffice", String.valueOf(existing.getIsHeadOffice()));

        branchMapper.updateEntity(existing, request, subsidiary, moduleTypes);
        existing.setStatus("PENDING");
        existing.setVerifiedBy(null);
        existing.setVerifiedDate(null);
        existing.setUpdatedBy(getCurrentUser());
        existing.setUpdatedDate(LocalDateTime.now());

        BranchResponse response = branchMapper.toObject(branchRepository.save(existing));

        // Build diff: only fields that actually changed
        Map<String, String> after = new HashMap<>();
        after.put("name", String.valueOf(existing.getName()));
        after.put("branchCode", String.valueOf(existing.getBranchCode()));
        after.put("legacyCode", String.valueOf(existing.getLegacyCode()));
        after.put("terminalId", String.valueOf(existing.getTerminalId()));
        after.put("settlementAccount", String.valueOf(existing.getSettlementAccount()));
        after.put("commissionAccount", String.valueOf(existing.getCommissionAccount()));
        after.put("fxgainAccount", String.valueOf(existing.getFxgainAccount()));
        after.put("sharedAccount", String.valueOf(existing.getSharedAccount()));
        after.put("currency", String.valueOf(existing.getCurrency()));
        after.put("isSpecialRate", String.valueOf(existing.getIsSpecialRate()));
        after.put("specialRateCode", String.valueOf(existing.getSpecialRateCode()));
        after.put("isHeadOffice", String.valueOf(existing.getIsHeadOffice()));

        Map<String, Map<String, String>> changes = new HashMap<>();
        for (String field : before.keySet()) {
            String oldVal = before.get(field);
            String newVal = after.get(field);
            if (!oldVal.equals(newVal)) {
                changes.put(field, Map.of("from", oldVal, "to", newVal));
            }
        }

        audit.log("Branch Configuration", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                Map.of("id", id, "changes", changes),
                "Branch '" + existing.getName() + "' (code: " + existing.getBranchCode() + ") updated by " + getCurrentUser() + (changes.isEmpty() ? " (no field changes)" : ""));
        return ResponseBuilder.success(response, "Branch updated successfully");
    }

    private List<ModuleType> resolveModuleTypes(BranchRequest request) {
        Set<Long> moduleTypeIds = new LinkedHashSet<>();
        if (request.getModuleTypeIds() != null) {
            moduleTypeIds.addAll(request.getModuleTypeIds().stream().filter(java.util.Objects::nonNull).toList());
        }
        if (request.getModuleTypeId() != null) {
            moduleTypeIds.add(request.getModuleTypeId());
        }
        if (moduleTypeIds.isEmpty()) {
            throw new ResourceValidationException("At least one module type id is required");
        }

        List<ModuleType> moduleTypes = moduleTypeRepo.findAllById(moduleTypeIds);
        if (moduleTypes.size() != moduleTypeIds.size()) {
            throw new ResourceValidationException("One or more module type ids are invalid");
        }
        return moduleTypes;
    }

    private void validateHeadOfficeAvailability(List<ModuleType> moduleTypes, Long excludeBranchId) {
        for (ModuleType moduleType : moduleTypes) {
            boolean headOfficeExists = excludeBranchId == null
                    ? branchRepository.existsByModuleType_IdAndIsHeadOfficeTrue(moduleType.getId())
                    : branchRepository.existsByModuleType_IdAndIsHeadOfficeTrueAndIdNot(moduleType.getId(), excludeBranchId);
            if (headOfficeExists) {
                Branch existingHead = branchRepository.findFirstByModuleType_IdAndIsHeadOfficeTrue(moduleType.getId())
                        .orElse(null);
                String headLabel = existingHead != null
                        ? "'" + existingHead.getName() + " (" + existingHead.getBranchCode() + ")'"
                        : "another branch";
                throw new ResourceValidationException(
                        headLabel + " is already the head office for module type '" + moduleType.getModuleName() + "'. Remove it before setting a new head office.");
            }
        }
    }

    private void validateLegacyCodeAvailability(BranchRequest request, List<ModuleType> moduleTypes) {
        for (ModuleType moduleType : moduleTypes) {
            if (branchRepository.existsByLegacyCodeIgnoreCaseAndSubsidiary_IdAndModuleType_IdAndCurrency(
                    request.getLegacyCode(), request.getSubsidiaryId(), moduleType.getId(), request.getCurrency())) {
                throw new DuplicateKeyException(
                        "Branch with legacy code " + request.getLegacyCode() + " already exists for subsidiary " + request.getSubsidiaryId() +
                                ", module type '" + moduleType.getModuleName() + "' and currency " + request.getCurrency());
            }
        }
    }

    private void validateBranchCodeAvailability(String branchCode, List<ModuleType> moduleTypes, Long branchId) {
        for (ModuleType moduleType : moduleTypes) {
            if (branchRepository.existsByBranchCodeIgnoreCaseAndModuleTypeAndIdNot(branchCode, moduleType, branchId == null ? -1L : branchId)) {
                throw new DuplicateKeyException(
                        "Branch with code " + branchCode + " already exists for module type '" + moduleType.getModuleName() + "'");
            }
        }
    }

    @Transactional(readOnly = true)
    public ApiResponse<BranchResponse> findById(Long id) {
        Branch branch = branchRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found"));
        BranchResponse response = branchMapper.toObject(branch);
        audit.log("Branch Configuration", AuditEventType.READ, AuditEventStatus.SUCCESS,
                Map.of("id", id, "branchCode", branch.getBranchCode()),
                "Branch '" + branch.getName() + "' (code: " + branch.getBranchCode() + ") viewed by " + getCurrentUser());
        return ResponseBuilder.success(response, "Branch found");
    }

    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<BranchResponse>> fetchBranches(int page, int size, String sortBy, String direction, String status, String searchValue, Long moduleTypeId, Long subsidiaryId, BranchType branchType) {
        String validatedSortBy = (sortBy == null || sortBy.isBlank()) ? "id" : sortBy;
        String validatedDirection = (direction == null || direction.isBlank()) ? "desc" : direction;

        Sort userSort = validatedDirection.equalsIgnoreCase("desc")
            ? Sort.by(validatedSortBy).descending()
            : Sort.by(validatedSortBy).ascending();
        Sort sort = Sort.by(Sort.Order.desc("isHeadOffice")).and(userSort);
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
        audit.log("Branch Configuration", AuditEventType.READ, AuditEventStatus.SUCCESS,
                Map.of("page", page, "size", size, "totalResults", branchPage.getTotalElements()),
                "Branch list viewed by " + getCurrentUser() + " (page " + page + ", " + branchPage.getTotalElements() + " total records)");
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
        audit.log("Branch Configuration",
                normalizedAction.equals("VERIFIED") ? AuditEventType.APPROVE : AuditEventType.REJECT,
                AuditEventStatus.SUCCESS,
                Map.of("id", id, "branchCode", branch.getBranchCode(), "action", normalizedAction),
                "Branch '" + branch.getName() + "' (code: " + branch.getBranchCode() + ") " + normalizedAction.toLowerCase() + " by " + currentUser);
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
