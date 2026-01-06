package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.GlMaintenanceDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.*;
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
    private final SubsidiaryConfigRepo subsidiaryRepository;
    private final CurrencyRepository currencyRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Override
    @Transactional
    public GlMaintenanceDTO createGlMaintenance(GlMaintenanceDTO dto) {
        Subsidiary subsidiary = subsidiaryRepository.findById(dto.getSubsidiaryId())
                .orElseThrow(() -> new ResourceNotFoundException("Subsidiary not found with id: " + dto.getSubsidiaryId()));

        Currency currency = currencyRepository.findById(dto.getCurrencyId())
                .orElseThrow(() -> new ResourceNotFoundException("Currency not found with id: " + dto.getCurrencyId()));

        ModuleType moduleType = moduleTypeRepository.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found with id: " + dto.getModuleTypeId()));

        GlMaintenance entity = mapToEntity(dto, subsidiary, currency, moduleType);
        GlMaintenance saved = glMaintenanceRepository.save(entity);
        audit.log("GL Maintenance", AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("creating Account number", dto), "Created By: " + getFullNameOrEmail());
        return mapToDTO(saved);
    }

    @Override
    @Transactional
    public GlMaintenanceDTO updateGlMaintenance(Long id, GlMaintenanceDTO dto) {

        GlMaintenance existing = glMaintenanceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + id));

        Subsidiary subsidiary = subsidiaryRepository.findById(dto.getSubsidiaryId())
                .orElseThrow(() -> new ResourceNotFoundException("Subsidiary not found with id: " + dto.getSubsidiaryId()));

        Currency currency = currencyRepository.findById(dto.getCurrencyId())
                .orElseThrow(() -> new ResourceNotFoundException("Currency not found with id: " + dto.getCurrencyId()));

        ModuleType moduleType = moduleTypeRepository.findById(dto.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found with id: " + dto.getModuleTypeId()));

        existing.setGlName(dto.getGlName());
        existing.setGlNumber(dto.getGlNumber());
        existing.setStatementAccountNumber(dto.getStatementAccountNumber());
        existing.setSubsidiary(subsidiary);
        existing.setCurrency(currency);
        existing.setModuleType(moduleType);
        existing.setProcessType(dto.getProcessType());
        existing.setReconType(dto.getReconType());
        existing.setVarianceCheck(dto.getVarianceCheck());
        existing.setHasSourceBalance(dto.getHasSourceBalance());
        existing.setHasDestBalance(dto.getHasDestBalance());
        existing.setAutoPosting(dto.getAutoPosting());
        existing.setPostingFile(dto.getPostingFile());
        existing.setTolerance(dto.getTolerance());
        existing.setAccessFee(dto.getAccessFee());
        existing.setStatus(dto.getStatus());
        existing.setUpdatedBy(getFullNameOrEmail());

        GlMaintenance updated = glMaintenanceRepository.save(existing);

        audit.log("GL Maintenance", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, Map.of("Updating GL Account number ID " + id + " to:", dto), "Updated By " + getFullNameOrEmail());

        return mapToDTO(updated);
    }

    @Override
    public GlMaintenanceDTO getGlMaintenanceById(Long id) {
        GlMaintenance entity = glMaintenanceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + id));
        return mapToDTO(entity);
    }

    @Override
    public Page<GlMaintenanceDTO> getAllGlMaintenance(Pageable pageable) {
        Page<GlMaintenance> entityPage = glMaintenanceRepository.findAll(pageable);
        return entityPage.map(this::mapToDTO);
    }


    @Override
    public Page<GlMaintenanceDTO> search(String keyword, Pageable pageable) {
        Page<GlMaintenance> results = glMaintenanceRepository.search(keyword, pageable);
        audit.log("GL Maintenance", AuditEventType.READ, AuditEventStatus.SUCCESS, Map.of("Searching GL account ", keyword), "Searched By " + getFullNameOrEmail());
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

    private GlMaintenanceDTO mapToDTO(GlMaintenance entity) {
        GlMaintenanceDTO dto = new GlMaintenanceDTO();
        dto.setId(entity.getId());
        dto.setGlName(entity.getGlName());
        dto.setGlNumber(entity.getGlNumber());
        dto.setStatementAccountNumber(entity.getStatementAccountNumber());
        dto.setSubsidiaryId(entity.getSubsidiary().getId());
        dto.setSubsidiaryName(entity.getSubsidiary().getSubsidiaryName());
        dto.setCurrencyId(entity.getCurrency().getId());
        dto.setCurrencyName(entity.getCurrency().getCurrencyName());
        dto.setModuleTypeId(entity.getModuleType().getId());
        dto.setModuleTypeName(entity.getModuleType().getModuleName());
        dto.setProcessType(entity.getProcessType());
        dto.setReconType(entity.getReconType());
        dto.setVarianceCheck(entity.getVarianceCheck());
        dto.setHasSourceBalance(entity.getHasSourceBalance());
        dto.setHasDestBalance(entity.getHasDestBalance());
        dto.setAutoPosting(entity.getAutoPosting());
        dto.setPostingFile(entity.getPostingFile());
        dto.setTolerance(entity.getTolerance());
        dto.setAccessFee(entity.getAccessFee());
        dto.setStatus(entity.getStatus());
    
        return dto;
    }

    private GlMaintenance mapToEntity(GlMaintenanceDTO dto, Subsidiary subsidiary, Currency currency, ModuleType moduleType) {
        GlMaintenance entity = new GlMaintenance();
        entity.setGlName(dto.getGlName());
        entity.setGlNumber(dto.getGlNumber());
        entity.setStatementAccountNumber(dto.getStatementAccountNumber());
        entity.setSubsidiary(subsidiary);
        entity.setCurrency(currency);
        entity.setModuleType(moduleType);
        entity.setProcessType(dto.getProcessType());
        entity.setReconType(dto.getReconType());
        entity.setVarianceCheck(dto.getVarianceCheck());
        entity.setHasSourceBalance(dto.getHasSourceBalance());
        entity.setHasDestBalance(dto.getHasDestBalance());
        entity.setAutoPosting(dto.getAutoPosting());
        entity.setPostingFile(dto.getPostingFile());
        entity.setTolerance(dto.getTolerance());
        entity.setAccessFee(dto.getAccessFee());
        entity.setStatus(dto.getStatus());
        entity.setCreatedBy(getFullNameOrEmail());
        entity.setUpdatedBy(getFullNameOrEmail());
        return entity;
    }
}