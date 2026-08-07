package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import co.ke.emtechhousee.emtr.exceptions.custom.DuplicateKeyException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubsidiaryConfigImpl implements SubsidiaryConfigService {
    private final UserRepository userRepo;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final AuditEventService auditEvent;

    @Override
    public String getFullNameOrEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String email = auth.getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName())
                .orElse(email);
    }

    @Override
    public void create(SubsidiaryRequestDTO dto) throws DuplicateKeyException {
        if (subsidiaryConfigRepo.findBySubsidiaryCode(dto.getSubsidiaryCode()).isPresent()) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_CREATION",
                    String.format("Subsidiary creation failed: code '%s' already exists", dto.getSubsidiaryCode()),
                    "Subsidiary", null, dto.getSubsidiaryName(), (Map<String,Object>) null);
            throw new DuplicateKeyException(
                    "Subsidiary Code '" + dto.getSubsidiaryCode() + "' already exists"
            );

        }
        Subsidiary subsidiaryConfig = new Subsidiary();
        BeanUtils.copyProperties(dto, subsidiaryConfig);
        subsidiaryConfig.setCreatedBy(getFullNameOrEmail());
        Subsidiary saved = subsidiaryConfigRepo.save(subsidiaryConfig);
        
        // CREATE: full entity snapshot in metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "SUBSIDIARY_CREATED",
                String.format("Subsidiary '%s' created", saved.getSubsidiaryName()),
                "Subsidiary", "subsidiary_" + saved.getId(), saved.getSubsidiaryName(), Map.of(
                        "subsidiaryId", saved.getId(),
                        "subsidiaryName", saved.getSubsidiaryName(),
                        "subsidiaryCode", saved.getSubsidiaryCode() != null ? saved.getSubsidiaryCode() : "",
                        "shortName", saved.getShortName() != null ? saved.getShortName() : "",
                        "status", saved.getStatus(),
                        "createdBy", saved.getCreatedBy() != null ? saved.getCreatedBy() : ""
                ));
    }


    @Override
    public Map<String, String> update(Long id, SubsidiaryRequestDTO dto) throws ApiException {
        Subsidiary existing = subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_UPDATE",
                            String.format("Subsidiary update failed: subsidiary with id %s not found", id),
                            "Subsidiary", "subsidiary_" + id, null, (Map<String,Object>) null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND");
                });

        if (subsidiaryConfigRepo.findBySubsidiaryCode(dto.getSubsidiaryCode()).isPresent()){
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_UPDATE",
                    String.format("Subsidiary update failed: code '%s' already exists", dto.getSubsidiaryCode()),
                    "Subsidiary", "subsidiary_" + id, existing.getSubsidiaryName(), (Map<String,Object>) null);
            throw new DuplicateKeyException("Subsidiary" + dto.getSubsidiaryCode() + "' already exists");
        }
        if (subsidiaryConfigRepo.existsBySubsidiaryNameAndIdNot(dto.getSubsidiaryName(), id)){
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_UPDATE",
                    String.format("Subsidiary update failed: name '%s' already exists", dto.getSubsidiaryName()),
                    "Subsidiary", "subsidiary_" + id, existing.getSubsidiaryName(), (Map<String,Object>) null);
            throw new DuplicateKeyException("Subsidiary'" + dto.getSubsidiaryCode() + "' already exists");
        }
        if (subsidiaryConfigRepo.findByShortName(dto.getShortName()).isPresent()) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_UPDATE",
                    String.format("Subsidiary update failed: short name '%s' already exists", dto.getShortName()),
                    "Subsidiary", "subsidiary_" + id, existing.getSubsidiaryName(), (Map<String,Object>) null);
            throw new DuplicateKeyException("Subsidiary'" + dto.getSubsidiaryCode() + "' already exists");
        }

        // Capture BEFORE state
        Subsidiary before = new Subsidiary();
        before.setId(existing.getId());
        before.setSubsidiaryName(existing.getSubsidiaryName());
        before.setSubsidiaryCode(existing.getSubsidiaryCode());
        before.setShortName(existing.getShortName());
        before.setStatus(existing.getStatus());

        BeanUtils.copyProperties(dto, existing, "id", "createdBy", "createdAt", "updatedAt");
        existing.setUpdatedBy(getFullNameOrEmail());
        subsidiaryConfigRepo.save(existing);

        // Capture AFTER state
        Subsidiary after = new Subsidiary();
        after.setId(existing.getId());
        after.setSubsidiaryName(existing.getSubsidiaryName());
        after.setSubsidiaryCode(existing.getSubsidiaryCode());
        after.setShortName(existing.getShortName());
        after.setStatus(existing.getStatus());

        // UPDATE: before/after overload
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "SUBSIDIARY_MODIFIED",
                String.format("Subsidiary '%s' updated", existing.getSubsidiaryName()),
                "Subsidiary", "subsidiary_" + existing.getId(), existing.getSubsidiaryName(),
                before, after, (Map<String,Object>) null);

        return Map.of("message", "Subsidiary updated successfully");
    }


    @Override
    public Map<String, String> softDelete(Long id) throws ApiException {
        Subsidiary e = subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_DELETION",
                            String.format("Subsidiary deletion failed: subsidiary with id %s not found", id),
                            "Subsidiary", "subsidiary_" + id, null, (Map<String,Object>) null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND");
                });

        // DELETE: capture full state before deletion for rollback
        Map<String, Object> deletedState = new HashMap<>();
        deletedState.put("subsidiaryId", e.getId());
        deletedState.put("subsidiaryName", e.getSubsidiaryName());
        deletedState.put("subsidiaryCode", e.getSubsidiaryCode() != null ? e.getSubsidiaryCode() : "");
        deletedState.put("shortName", e.getShortName() != null ? e.getShortName() : "");
        deletedState.put("statusBeforeDelete", e.getStatus());

        String subsidiaryName = e.getSubsidiaryName();
        e.setStatus(false);
        e.setUpdatedBy(getFullNameOrEmail());
        e.setDeletedBy(getFullNameOrEmail());
        subsidiaryConfigRepo.save(e);

        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "SUBSIDIARY_DELETED",
                String.format("Subsidiary '%s' deleted (soft)", subsidiaryName),
                "Subsidiary", "subsidiary_" + id, subsidiaryName, deletedState);
        
        return Map.of("message", "Subsidiary deactivated");
    }

    @Override
    public Subsidiary findById(Long id) throws ApiException {
        Subsidiary subsidiary = subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "SUBSIDIARY_VIEW",
                            String.format("Subsidiary view failed: subsidiary with id %s not found", id),
                            "Subsidiary", "subsidiary_" + id, null, (Map<String,Object>) null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND");
                });
        
        // VIEW (single): null metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "SUBSIDIARY_VIEWED",
                String.format("Subsidiary '%s' viewed", subsidiary.getSubsidiaryName()),
                "Subsidiary", "subsidiary_" + id, subsidiary.getSubsidiaryName(), (Map<String,Object>) null);
        
        return subsidiary;
    }


    @Override
    public Page<Subsidiary> search(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Subsidiary> results = subsidiaryConfigRepo.searchSubsidiaries(keyword, pageable);
        if (results.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No subsidiaries match the search term", "RESOURCE_NOT_FOUND");
        }
        
        // VIEW (list): null resourceId and metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "SUBSIDIARY_VIEWED",
                String.format("Subsidiaries list viewed: %d records", results.getTotalElements()),
                "Subsidiary", null, null, (Map<String,Object>) null);
        
        return results;
    }

}
