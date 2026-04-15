package co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.services;

import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.dto.SettlementGlConfigDTO;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.models.SettlementGlConfig;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.repository.SettlementGlConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SettlementGlConfigServiceImpl implements SettlementGlConfigService {

    private final SettlementGlConfigRepository repository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final CurrencyRepository currencyRepo;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;

    /** Get current authenticated user name */
    private String getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse(email);
    }

    /** CREATE: status=false, approvalStatus=PENDING */
    @Override
    @Transactional
    public SettlementGlConfigDTO createSettlementGlConfig(SettlementGlConfigDTO dto) {

        ModuleType module = moduleTypeRepo.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found"));

        Currency currency = currencyRepo.findById(dto.getCurrencyId())
                .orElseThrow(() -> new ResourceNotFoundException("Currency not found"));

        Subsidiary subsidiary = subsidiaryConfigRepo.findById(dto.getSubsidiaryId())
                .orElseThrow(() -> new ResourceNotFoundException("Subsidiary not found"));

        // DUPLICATE CHECK
        boolean exists = repository.existsByConfigTypeAndModuleType_IdAndCurrency_IdAndSubsidiary_Id(
                dto.getConfigType(),
                dto.getModuleTypeId(),
                dto.getCurrencyId(),
                dto.getSubsidiaryId()
        );

        if (exists) {
            throw new IllegalArgumentException(
                    "Settlement GL configuration already exists for "
                            + dto.getConfigType()
                            + " under module " + module.getModuleName()
                            + ", currency " + currency.getCurrencyName()
                            + " and subsidiary " + subsidiary.getSubsidiaryName()
            );
        }

        SettlementGlConfig entity = mapToEntity(dto, true);
        String currentUser = getCurrentUser();

        entity.setCreatedBy(currentUser);
        entity.setRequestedBy(currentUser);
        entity.setStatus(false);
        entity.setApprovalStatus(ApprovalStatus.PENDING);

        SettlementGlConfig saved = repository.save(entity);

        audit.log("Settlement GL Config", AuditEventType.CREATE, AuditEventStatus.SUCCESS,
                Map.of("GLAccount", dto.getGlAccount()), "Created by " + currentUser);

        return mapToDTO(saved);
    }

    /** UPDATE: Only editable fields, status & approvalStatus remain controlled by system */
    @Override
    @Transactional
    public SettlementGlConfigDTO updateSettlementGlConfig(Long id, SettlementGlConfigDTO dto) {
        SettlementGlConfig existing = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement GL Config not found"));

        existing = mapToEntity(dto, false, existing);
        existing.setUpdatedBy(getCurrentUser());
        String currentUser =  getCurrentUser();

        existing.setUpdatedBy(currentUser);
        existing.setRequestedBy(currentUser);

        existing.setStatus(false);
        existing.setApprovalStatus(ApprovalStatus.PENDING);
        existing.setReason(null);

        SettlementGlConfig saved = repository.save(existing);

        audit.log("Settlement GL Config", AuditEventType.UPDATE, AuditEventStatus.SUCCESS,
                Map.of("GLAccount", dto.getGlAccount()), "Updated by " + getCurrentUser());

        return mapToDTO(saved);
    }

    /** APPROVE */
    @Override
    @Transactional
    public SettlementGlConfigDTO approve(Long id) {
        return processApproval(id, true, null);
    }

    /** REJECT */
    @Override
    @Transactional
    public SettlementGlConfigDTO reject(Long id, String reason) {
        if (reason == null || reason.isBlank())
            throw new ResourceNotFoundException("Rejection reason required");
        return processApproval(id, false, reason.trim());
    }

    /** Internal approval/rejection logic */
    private SettlementGlConfigDTO processApproval(Long id, boolean isApprove, String reason) {
        SettlementGlConfig entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement GL Config not found"));

        if (entity.getApprovalStatus() != ApprovalStatus.PENDING)
            throw new ResourceNotFoundException("Only pending requests can be processed");

        String currentUser = getCurrentUser();

        if (isApprove && currentUser.equals(entity.getRequestedBy()))
            throw new ResourceNotFoundException("Maker cannot approve own request");

        entity.setApprovalStatus(isApprove ? ApprovalStatus.APPROVED
                : ApprovalStatus.REJECTED);
        entity.setStatus(isApprove); // status true only if approved
        entity.setReason(isApprove ? null : reason);
        entity.setVerifiedBy(currentUser);
        entity.setUpdatedBy(currentUser);

        repository.save(entity);

        audit.log("Settlement GL Config",
                isApprove ? AuditEventType.APPROVE : AuditEventType.REJECT,
                AuditEventStatus.SUCCESS,
                isApprove ? Map.of("id", id) : Map.of("id", id, "reason", reason),
                (isApprove ? "Approved" : "Rejected") + " by " + currentUser);

        return mapToDTO(entity);
    }

    /** GET BY ID */
    @Override
    public SettlementGlConfigDTO getById(Long id) {
        return repository.findById(id).map(this::mapToDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Settlement GL Config not found"));
    }

    /** PAGINATION */
    @Override
    public Page<SettlementGlConfigDTO> getAllPaginated(Pageable pageable) {
        return repository.findAll(pageable).map(this::mapToDTO);
    }

    /** SEARCH */
    @Override
    public Page<SettlementGlConfigDTO> search(String keyword, Pageable pageable) {
        String safeKeyword = keyword == null ? "" : keyword.trim().toLowerCase();
        return repository.search(safeKeyword, pageable).map(this::mapToDTO);
    }

    /** GET BY STATUS */
    @Override
    public List<SettlementGlConfigDTO> getByStatus(Boolean status) {
        return repository.findByStatus(status).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    /** GET BY APPROVAL STATUS */
    @Override
    public Page<SettlementGlConfigDTO> getByApprovalStatus(ApprovalStatus status, Pageable pageable) {
        return repository.findByApprovalStatus(status, pageable).map(this::mapToDTO);
    }

    /** DELETE */
    @Override
    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id))
            throw new ResourceNotFoundException("Settlement GL Config not found");
        repository.deleteById(id);
        audit.log("Settlement GL Config", AuditEventType.DELETE, AuditEventStatus.SUCCESS,
                Map.of("id", id), "Deleted by " + getCurrentUser());
    }

    /**MAPPING METHODS */

    private SettlementGlConfigDTO mapToDTO(SettlementGlConfig entity) {
        SettlementGlConfigDTO dto = new SettlementGlConfigDTO();
        dto.setId(entity.getId());
        dto.setGlAccount(entity.getGlAccount());
        dto.setConfigType(entity.getConfigType());
        dto.setModuleTypeId(entity.getModuleType().getId());
        dto.setModuleTypeName(entity.getModuleType().getModuleName());
        dto.setCurrencyId(entity.getCurrency().getId());
        dto.setCurrencyName(entity.getCurrency().getCurrencyName());
        dto.setSubsidiaryId(entity.getSubsidiary().getId());
        dto.setSubsidiaryName(entity.getSubsidiary().getSubsidiaryName());
        dto.setStatus(entity.getStatus());
        dto.setReason(entity.getReason());
        dto.setApprovalStatus(entity.getApprovalStatus());
        dto.setCreatedBy(entity.getCreatedBy());
        dto.setVerifiedBy(entity.getVerifiedBy());
        return dto;
    }

    /** Map DTO -> Entity cleanly */
    private SettlementGlConfig mapToEntity(SettlementGlConfigDTO dto, boolean isNew, SettlementGlConfig... existing) {
        ModuleType module = moduleTypeRepo.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found"));
        Currency currency = currencyRepo.findById(dto.getCurrencyId())
                .orElseThrow(() -> new ResourceNotFoundException("Currency not found"));
        Subsidiary subsidiary = subsidiaryConfigRepo.findById(dto.getSubsidiaryId())
                .orElseThrow(() -> new ResourceNotFoundException("Subsidiary not found"));

        SettlementGlConfig entity = isNew ? new SettlementGlConfig() : existing[0];

        entity.setGlAccount(dto.getGlAccount());
        entity.setConfigType(dto.getConfigType());
        entity.setModuleType(module);
        entity.setCurrency(currency);
        entity.setSubsidiary(subsidiary);

        // Only allow status/approvalStatus changes via approval process
        if (!isNew) {
            entity.setReason(dto.getReason());
        }

        return entity;
    }
}
