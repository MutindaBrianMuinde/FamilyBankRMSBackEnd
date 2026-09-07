package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubsidiaryConfigImpl implements SubsidiaryConfigService {
    private final UserRepository userRepo;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final AuditTrailProvider audit;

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
            audit.log("SUBSIDIARY_CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.FAILED, null, String.format("Failed to create subsidiary: Code '%s' already exists", dto.getSubsidiaryCode()));
            throw new DuplicateKeyException(
                    "Subsidiary Code '" + dto.getSubsidiaryCode() + "' already exists"
            );

        }
        Subsidiary subsidiaryConfig = new Subsidiary();
        BeanUtils.copyProperties(dto, subsidiaryConfig);
        subsidiaryConfig.setCreatedBy(getFullNameOrEmail());
        Subsidiary saved = subsidiaryConfigRepo.save(subsidiaryConfig);
        audit.log("SUBSIDIARY_CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, String.format("Created subsidiary '%s' with code '%s'", saved.getSubsidiaryName(), saved.getSubsidiaryCode()));
    }


    @Override
    public Map<String, String> update(Long id, SubsidiaryRequestDTO dto) throws ApiException {
        subsidiaryConfigRepo.findById(id)
                .ifPresentOrElse(existing -> {

                    if (!existing.getSubsidiaryCode().equals(dto.getSubsidiaryCode()) &&
                    subsidiaryConfigRepo.existsBySubsidiaryCodeAndIdNot(dto.getSubsidiaryCode(), id)){
                        throw new DuplicateKeyException("Duplicate Key Exists");
                    }

                    if (!existing.getShortName().equals(dto.getShortName()) &&
                            subsidiaryConfigRepo.existsByShortNameAndIdNot(dto.getShortName(), id)){
                        throw new DuplicateKeyException("Duplicate Key Exists");
                    }

                    if (!existing.getSubsidiaryName().equals(dto.getSubsidiaryName()) &&
                            subsidiaryConfigRepo.existsBySubsidiaryNameAndIdNot(dto.getSubsidiaryName(), id)){
                        throw new DuplicateKeyException("Duplicate Key Exists");
                    }

                    String oldCode = existing.getSubsidiaryCode();
                    String oldName = existing.getSubsidiaryName();
                    String oldShortName = existing.getShortName();

                    BeanUtils.copyProperties(dto, existing, "id", "createdBy", "createdAt", "updatedAt");
                    existing.setUpdatedBy(getFullNameOrEmail());
                    subsidiaryConfigRepo.save(existing);

                    String newCode = existing.getSubsidiaryCode();
                    String newName = existing.getSubsidiaryName();
                    String newShortName = existing.getShortName();
                    Map<String, Object> changes = new LinkedHashMap<>();
                    if (!Objects.equals(oldCode, newCode))
                        changes.put("subsidiaryCode", Map.of("from", oldCode, "to", newCode));
                    if (!Objects.equals(oldName, newName))
                        changes.put("subsidiaryName", Map.of("from", oldName, "to", newName));
                    if (!Objects.equals(oldShortName, newShortName))
                        changes.put("description", Map.of("from", oldShortName, "to", newShortName));

                    audit.log("SUBSIDIARY_CONFIGURATIONS", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, changes.isEmpty() ? null : changes,
                            "Updated subsidiary configuration",
                            existing.getUpdatedBy()
                    );

                }, () -> {
                    throw new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND");
                });

        return Map.of("message", "Subsidiary updated successfully");
    }


    @Override
    public Map<String, String> softDelete(Long id) throws ApiException {
        Subsidiary e = subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND"));

        String oldStatus = String.valueOf(e.getStatus());
        e.setStatus(false);
        e.setUpdatedBy(getFullNameOrEmail());
        e.setDeletedBy(getFullNameOrEmail());
        subsidiaryConfigRepo.save(e);

        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("status", Map.of("from", oldStatus, "to", "false"));

        audit.log("SUBSIDIARY_CONFIGURATIONS", AuditEventType.DELETE, AuditEventStatus.SUCCESS, changes, "Soft deleted subsidiary configuration: " + e.getSubsidiaryName(), e.getDeletedBy());
        return Map.of("message", "Subsidiary deactivated");
    }

    @Override
    public Subsidiary findById(Long id) throws ApiException {
        return subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND"));
    }


    @Override
    public Page<Subsidiary> search(String keyword, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<Subsidiary> results = subsidiaryConfigRepo.searchSubsidiaries(keyword, pageable);
        if (results.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No subsidiaries match the search term", "RESOURCE_NOT_FOUND");
        }
        return results;
    }

}
