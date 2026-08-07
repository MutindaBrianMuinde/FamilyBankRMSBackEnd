package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;

import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.DuplicateResourceException;
import co.ke.emtechhousee.emtr.exceptions.custom.MakerCheckerFailException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.GlMaintenanceDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ApprovalStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.*;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import lombok.RequiredArgsConstructor;
import java.util.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GlMaintenanceServiceImpl implements GlMaintenanceService {

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final CurrencyRepository currencyRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;
    private final ReconBranchesRepository reconBranchesRepository;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Override
    @Transactional
    public GlMaintenanceDTO createGlMaintenance(GlMaintenanceDTO dto) {
        List<Currency> currencies = new ArrayList<>();
        if (dto.getCurrencyIds() != null && !dto.getCurrencyIds().isEmpty()) {
            currencies = currencyRepository.findAllById(dto.getCurrencyIds());
            if (currencies.size() != dto.getCurrencyIds().size()) {
                throw new ResourceNotFoundException("Some currencies were not found");
            }
        }

        ModuleType moduleType = moduleTypeRepository.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found with id: " + dto.getModuleTypeId()));

        //  DUPLICATE CHECK
        boolean exists = glMaintenanceRepository
                .existsByGlNameIgnoreCaseAndGlNumberAndModuleType_Id(
                        dto.getGlName(),
                        dto.getGlNumber(),
                        dto.getModuleTypeId()
                );

        if (exists) {
            throw new DuplicateResourceException(
                    "GL Maintenance already exists for GL Name: " + dto.getGlName()
                            + ", GL Number: " + dto.getGlNumber()
                            + ", Module: " + moduleType.getModuleName()
            );
        }


        GlMaintenance entity = mapToEntity(dto, currencies, moduleType);
        entity.setApprovalStatus(ApprovalStatus.PENDING);
        entity.setStatus(false);
        entity.setRequestedBy(getFullNameOrEmail());
        entity.setCreatedBy(getFullNameOrEmail());
        GlMaintenance saved = glMaintenanceRepository.save(entity);
        audit.log("GL Maintenance", AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("creating Account number", dto), "Created By: " + getFullNameOrEmail());
        return mapToDTO(saved);
    }

    @Override
    @Transactional
    public GlMaintenanceDTO updateGlMaintenance(Long id, GlMaintenanceDTO dto) {

        GlMaintenance existing = glMaintenanceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + id));

        List<Currency> currencies = new ArrayList<>();
        if (dto.getCurrencyIds() != null && !dto.getCurrencyIds().isEmpty()) {
            currencies = currencyRepository.findAllById(dto.getCurrencyIds());
            if (currencies.size() != dto.getCurrencyIds().size()) {
                throw new ResourceNotFoundException("Some currencies were not found");
            }
        }

        ModuleType moduleType = moduleTypeRepository.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found with id: " + dto.getModuleTypeId()));

        //  DUPLICATE CHECK
        boolean exists = glMaintenanceRepository
                .existsByGlNameIgnoreCaseAndGlNumberAndModuleType_IdAndIdNot(
                        dto.getGlName(),
                        dto.getGlNumber(),
                        dto.getModuleTypeId(),
                        id
                );

        if (exists) {
            throw new DuplicateResourceException(
                    "GL Maintenance already exists for GL Name: " + dto.getGlName()
                            + ", GL Number: " + dto.getGlNumber()
                            + ", Module: " + moduleType.getModuleName()
            );
        }

        existing.setGlName(dto.getGlName());
        existing.setGlNumber(dto.getGlNumber());
        existing.setStatementAccountNumber(dto.getStatementAccountNumber());
        existing.setModuleType(moduleType);
        existing.setAllowFileMiss(dto.getAllowFileMiss());
        existing.setFlagVarianceAsCharge(dto.getFlagVarianceAsCharge());
        existing.setCurrencies(currencies);
        existing.setTolerance(dto.getTolerance());
        existing.setAccessFee(dto.getAccessFee());
        existing.setApprovalStatus(ApprovalStatus.PENDING);
        existing.setReason(null);
        existing.setVerifiedBy(null);
        existing.setStatus(false);
        existing.setUpdatedBy(getFullNameOrEmail());

        GlMaintenance updated = glMaintenanceRepository.save(existing);

        if (dto.getBranchIds() != null && !dto.getBranchIds().isEmpty()) {
          List<Long> uniqueBranchIds = dto.getBranchIds().stream().distinct().toList();

            List<ReconBranches> branches = reconBranchesRepository.findAllByIdWithGls(new HashSet<>(uniqueBranchIds));

            if (branches.size() != uniqueBranchIds.size()) {
                Set<Long> foundIds = branches.stream()
                        .map(ReconBranches::getId)
                        .collect(Collectors.toSet());
                List<Long> missing = uniqueBranchIds.stream()
                        .filter(bid -> !foundIds.contains(bid))
                        .toList();
                throw new ResourceNotFoundException("The following branch IDs were not found: " + missing);
            }

            List<ReconBranches> toUpdate = branches.stream().filter(b -> b.getGlMaintenances().stream().noneMatch(g -> g.getId().equals(updated.getId()))).toList();
            if (!toUpdate.isEmpty()) {
                for (ReconBranches branch : toUpdate) {
                    branch.getGlMaintenances().add(updated);
                }
                reconBranchesRepository.saveAll(toUpdate);
            } else {

            }
        }

        audit.log("GL Maintenance", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, Map.of("Updating GL Account number ID " + id + " to:", dto), "Updated By " + getFullNameOrEmail());

        return mapToDTO(updated);
    }

    @Transactional
    public GlMaintenanceDTO approve(Long id) {

        GlMaintenance gl = glMaintenanceRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("GL not found"));

        if (gl.getApprovalStatus() != ApprovalStatus.PENDING) {
            throw new ResourceNotFoundException("Only pending requests can be approved");
        }

        String checker = getFullNameOrEmail();

       if (checker.equals(gl.getRequestedBy())) {
           throw new MakerCheckerFailException();
       }

        gl.setApprovalStatus(ApprovalStatus.APPROVED);
        gl.setStatus(true);
        gl.setVerifiedBy(checker);
        gl.setUpdatedBy(checker);

        audit.log("GL Maintenance", AuditEventType.APPROVE, AuditEventStatus.SUCCESS, Map.of("glId", id), "Approved By " + checker);

        return mapToDTO(gl);
    }

    @Transactional
    public GlMaintenanceDTO reject(Long id, String reason) {

        if (reason == null || reason.isBlank()) {
            throw new ResourceNotFoundException("Rejection reason is required and cannot be empty");
        }

        GlMaintenance gl = glMaintenanceRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("GL not found"));

        if (gl.getApprovalStatus() != ApprovalStatus.PENDING) {
            throw new ResourceNotFoundException("Only pending requests can be rejected");
        }

        String checker = getFullNameOrEmail();

        gl.setApprovalStatus(ApprovalStatus.REJECTED);
        gl.setReason(reason);
        gl.setVerifiedBy(checker);
        gl.setUpdatedBy(checker);
        gl.setStatus(false);

        audit.log("GL Maintenance", AuditEventType.REJECT, AuditEventStatus.SUCCESS, Map.of("glId", id, "reason", reason), "Rejected By " + checker);

        return mapToDTO(gl);
    }



    @Override
    public GlMaintenanceDTO getGlMaintenanceById(Long id) {
        GlMaintenance entity = glMaintenanceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + id));
        return mapToDTO(entity);
    }

    
    @Override
    public List<GlMaintenanceDTO> getGls() {
        return glMaintenanceRepository.findAll()
                .stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }


    @Override
    public Page<GlMaintenanceDTO> getAllGlMaintenance(Pageable pageable) {
        Page<GlMaintenance> entityPage = glMaintenanceRepository.findAll(pageable);
        return entityPage.map(this::mapToDTO);
    }

    @Override
    public Page<GlMaintenanceDTO> getAllByApprovalStatus(ApprovalStatus approvalStatus, Pageable pageable) {
        Page<GlMaintenance> entityPage = glMaintenanceRepository.findByApprovalStatus(approvalStatus, pageable);
        return entityPage.map(this::mapToDTO);
    }


    @Override
    public Page<GlMaintenanceDTO> search(String keyword, Boolean activeOnly, Pageable pageable) {

        Page<GlMaintenance> results;

        if (Boolean.TRUE.equals(activeOnly)) {
            results = glMaintenanceRepository.searchActiveApproved(
                    keyword,
                    ApprovalStatus.APPROVED,
                    true,
                    pageable
            );
        } else {
            results = glMaintenanceRepository.search(keyword, pageable);
        }

        audit.log(
                "GL Maintenance",
                AuditEventType.READ,
                AuditEventStatus.SUCCESS,
                Map.of(
                        "keyword", keyword,
                        "activeOnly", activeOnly
                ),
                "Searched By " + getFullNameOrEmail()
        );

        return results.map(this::mapToDTO);
    }

    @Override
    @Transactional
    public void deleteGlMaintenance(Long id) {
        if (!glMaintenanceRepository.existsById(id)) {
            throw new ResourceNotFoundException("GL Maintenance not found with id: " + id);
        }
        audit.log("GL Maintenance", AuditEventType.DELETE, AuditEventStatus.SUCCESS, Map.of("Deleting GL Account number ID " , id), "Updated By " + getFullNameOrEmail());
        glMaintenanceRepository.deleteById(id);
    }

    @Override
    public List<GlMaintenanceDTO> getGlMaintenanceByStatus(Boolean status) {
        return glMaintenanceRepository.findByStatus(status).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Override
    public List<GlMaintenanceDTO> getActiveGlMaintenanceByModuleTypeId(Long moduleTypeId) {
        return glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Override
    public boolean hasActiveGlWithFlagVarianceAsCharge(Long moduleTypeId) {
        return glMaintenanceRepository.existsActiveGlWithFlagVarianceAsChargeUnderModuleType(moduleTypeId);
    }

    private GlMaintenanceDTO mapToDTO(GlMaintenance entity) {
        GlMaintenanceDTO dto = new GlMaintenanceDTO();
        dto.setId(entity.getId());
        dto.setGlName(entity.getGlName());
        dto.setGlNumber(entity.getGlNumber());
        dto.setStatementAccountNumber(entity.getStatementAccountNumber());
        dto.setModuleTypeId(entity.getModuleType().getId());
        if (entity.getCurrencies() != null) {
            dto.setCurrencyIds(entity.getCurrencies().stream().map(Currency::getId).collect(Collectors.toList()));
            dto.setCurrencyNames(entity.getCurrencies().stream().map(Currency::getCurrencyName).collect(Collectors.toList()));
        }
        dto.setAllowFileMiss(entity.getAllowFileMiss());
        dto.setFlagVarianceAsCharge(entity.getFlagVarianceAsCharge());
        dto.setModuleTypeName(entity.getModuleType().getModuleName());
        dto.setTolerance(entity.getTolerance());
        dto.setAccessFee(entity.getAccessFee());
        dto.setStatus(entity.getStatus());
        dto.setReason(entity.getReason());
        dto.setBranchIds(reconBranchesRepository.findBranchIdsByGlId(entity.getId()));
        dto.setApprovalStatus(entity.getApprovalStatus());
        dto.setCreatedBy(entity.getCreatedBy());
        dto.setVerifiedBy(entity.getVerifiedBy());
    
        return dto;
    }

    private GlMaintenance mapToEntity(GlMaintenanceDTO dto, List<Currency> currencies, ModuleType moduleType) {
        GlMaintenance entity = new GlMaintenance();
        entity.setGlName(dto.getGlName());
        entity.setGlNumber(dto.getGlNumber());
        entity.setAllowFileMiss(dto.getAllowFileMiss());
        entity.setFlagVarianceAsCharge(dto.getFlagVarianceAsCharge());
        entity.setStatementAccountNumber(dto.getStatementAccountNumber());
        entity.setModuleType(moduleType);
        entity.setCurrencies(currencies);
        entity.setTolerance(dto.getTolerance());
        entity.setAccessFee(dto.getAccessFee());
        entity.setCreatedBy(getFullNameOrEmail());
        return entity;
    }
}
