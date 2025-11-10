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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubsidiaryConfigImpl implements SubsidiaryConfigService{
    private final UserRepository userRepo;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;
    private final AuditTrailProvider audit;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Override
    public void create(SubsidiaryRequestDTO dto) throws DuplicateKeyException {
        if (subsidiaryConfigRepo.findBySubsidiaryCode(dto.getSubsidiaryCode()).isPresent()) {
            audit.log("STANDARD CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.FAILED, null, "Failed to create subsidiary config");
            throw new DuplicateKeyException(
                    "Subsidiary Code '" + dto.getSubsidiaryCode() + "' already exists"
            );

        }
        Subsidiary subsidiaryConfig = new Subsidiary();
        BeanUtils.copyProperties(dto, subsidiaryConfig);
        subsidiaryConfig.setCreatedBy(getFullNameOrEmail());
        subsidiaryConfigRepo.save(subsidiaryConfig);
        audit.log("STANDARD CONFIGURATIONS", AuditEventType.CREATE, AuditEventStatus.SUCCESS, null, "Created new subsidiary");
    }


    @Override
    public Map<String, String> update(Long id, SubsidiaryRequestDTO dto) throws ApiException {
        Subsidiary existing = subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND"));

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

        audit.log("STANDARD CONFIGURATIONS", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, changes.isEmpty() ? null : changes,
                "Updated subsidiary configuration",
                existing.getUpdatedBy()
        );

        return Map.of("message", "Subsidiary updated successfully");
    }


    @Override
    public Map<String, String> softDelete(Long id) throws ApiException {
        Subsidiary e = subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND"));

        e.setStatus(false);
        e.setUpdatedBy(getFullNameOrEmail());
        e.setDeletedBy(getFullNameOrEmail());
        subsidiaryConfigRepo.save(e);
        audit.log("STANDARD CONFIGURATIONS", AuditEventType.DEACTIVATE, AuditEventStatus.SUCCESS, null, "Deactivated subsidiary configuration");
        return Map.of("message", "Subsidiary deactivated");
    }

    @Override
    public Subsidiary findById(Long id) throws ApiException {
        return subsidiaryConfigRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Subsidiary not found", "RESOURCE_NOT_FOUND"));
    }


    @Override
    public Page<Subsidiary> findAll(int page, int size, String sortField, String sortDirection) throws ApiException {
        Pageable pageable = PageRequest.of(page, size);

        Page<Subsidiary> pagedData = subsidiaryConfigRepo.findAll(pageable);

        if (pagedData.isEmpty()) {
            new ApiException(HttpStatus.NOT_FOUND, "No subsidiaries found", "RESOURCE_NOT_FOUND");
        }

        List<Subsidiary> sortedPageContent = pagedData.getContent().stream()
                .sorted((a, b) -> {
                    try {
                        var field = a.getClass().getDeclaredField(sortField);
                        field.setAccessible(true);

                        Object val1 = field.get(a);
                        Object val2 = field.get(b);

                        if (!(val1 instanceof Comparable) || !(val2 instanceof Comparable)) {
                            throw new IllegalArgumentException("Sorting not supported for field: " + sortField);
                        }

                        Comparable c1 = (Comparable) val1;
                        Comparable c2 = (Comparable) val2;

                        return sortDirection.equalsIgnoreCase("desc")
                                ? c2.compareTo(c1)
                                : c1.compareTo(c2);

                    } catch (NoSuchFieldException ex) {
                        throw new RuntimeException(new IllegalArgumentException("Invalid sort field: " + sortField));
                    } catch (Exception ex) {
                        throw new RuntimeException(new IllegalArgumentException("Sorting failed, check data field types"));
                    }
                })
                .toList();

        return new PageImpl<>(sortedPageContent, pageable, pagedData.getTotalElements());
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
