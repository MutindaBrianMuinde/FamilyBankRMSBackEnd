package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.services;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.dto.FileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.DuplicateResourceException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;


@Service
@RequiredArgsConstructor
public class FileConfigService {
    
    private final FileConfigRepository fileConfigRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final UserService userService;
    private final AuditTrailProvider audit;
    private final AuditEventService auditEvent;
    private final ModuleSessionRepository moduleSessionRepository;


    @Transactional
    public FileConfigDTO create(FileConfigDTO dto) {

        // Validate GL Maintenance exists
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
                .orElseThrow(() -> {

                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                            String.format("File config creation failed: GL Maintenance with id %s not found.", dto.getGlMaintenanceId()),
                            "File Config", null, "file-config-" + dto.getFileName(), (Map<String,Object>) null);

                    return new ResourceNotFoundException(
                            "GL Maintenance not found with id: " + dto.getGlMaintenanceId());
                });

        // Ensure GL Maintenance is not deleted
        if (glMaintenance.getDeletedBy() != null) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                    String.format("File config creation failed: GL Maintenance with id %s has a deleted version. restore it to start using", dto.getGlMaintenanceId()),
                    "File Config", null, "file-config-" + dto.getFileName(), (Map<String,Object>) null);
            throw new ResourceNotFoundException(
                    "GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
        }

        ModuleType moduleType = glMaintenance.getModuleType();
        ModuleSession session = null;

        validateMultipleBalances(dto, moduleType);

        // Handle session logic only when module requires sessions
        if (Boolean.TRUE.equals(moduleType.getHasSessions())) {

            if (dto.getSessionId() == null) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.ERROR, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                        String.format("File config creation failed: Session specification is required for this module", dto.getGlMaintenanceId()),
                        "File Config", null, "file-config-" + dto.getFileName(), (Map<String,Object>) null);

                throw new ResourceValidationException("Session is required for this module");
            }

            session = moduleSessionRepository.findById(dto.getSessionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Session not found"));

            if (!session.getModuleType().getId().equals(moduleType.getId())) {
                throw new ResourceValidationException("Session does not belong to this module");
            }
        } else {

            if (dto.getSessionId() != null) {
                throw new ResourceValidationException("This module does not support sessions");
            }
        }

        // Duplicate check
        boolean exists;

        if (session != null) {
            exists = fileConfigRepository.existsByFileNameAndFileTypeAndSession(
                    dto.getFileName(),
                    dto.getFileType(),
                    session
            );
        } else {
            exists = fileConfigRepository.existsByFileNameAndFileTypeAndSessionIsNull(
                    dto.getFileName(),
                    dto.getFileType()
            );
        }

//        if (exists) {
//            throw new DuplicateResourceException(
//                    "File Config already exists for FileName: " + dto.getFileName()
//                            + " and FileType: " + dto.getFileType()
//            );
//        }

        // Create entity
        FileConfig fileConfig = new FileConfig();
        fileConfig.setGlMaintenance(glMaintenance);
        fileConfig.setSession(session);
        fileConfig.setFileType(dto.getFileType());
        fileConfig.setSourceType(dto.getSourceType());
        fileConfig.setFileName(dto.getFileName());
        fileConfig.setFileDateFormat(dto.getFileDateFormat());
        fileConfig.setFileHasDate(dto.getFileHasDate());
        fileConfig.setFileExtension(dto.getFileExtension());
        fileConfig.setMultipleBalances(dto.getMultipleBalances() != null ? dto.getMultipleBalances() : false);
        fileConfig.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
        fileConfig.setCreatedBy(userService.getFullNameOrEmail());

        FileConfig saved = fileConfigRepository.save(fileConfig);

        audit.log(
                "File Configs",
                AuditEventType.CREATE,
                AuditEventStatus.SUCCESS,
                Map.of("Creating File Config", dto),
                "Created By " + userService.getFullNameOrEmail()
        );

        return mapToDTO(saved);
    }
    
    public FileConfigDTO getById(Long id) {
        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
            .orElseThrow(() -> new ResourceNotFoundException("File Config not found with id: " + id));
        return mapToDTO(fileConfig);
    }
    
    public Page<FileConfigDTO> getAllFileConfigs(Pageable pageable) {
        Page<FileConfig> entityPage = fileConfigRepository.findAll(pageable);
        return entityPage.map(this::mapToDTO);
    }

    public Page<FileConfigDTO> search(String keyword, Pageable pageable) {
        Page<FileConfig> results = fileConfigRepository.search(keyword, pageable);
        audit.log("File Configs ", AuditEventType.READ, AuditEventStatus.SUCCESS, Map.of("Searching File Configs " , keyword), "Searched By " + userService.getFullNameOrEmail());

        return results.map(this::mapToDTO);
    }
    
    public List<FileConfigDTO> getByGlMaintenanceId(Long glMaintenanceId) {
        if (!glMaintenanceRepository.existsById(glMaintenanceId)) {
            throw new ResourceNotFoundException(
                "GL Maintenance not found with id: " + glMaintenanceId);
        }

        return fileConfigRepository.findByGlMaintenanceId(glMaintenanceId).stream()
            .map(this::mapToDTO)
            .collect(Collectors.toList());
    }

    public List<FileConfigDTO> getByModuleTypeId(Long moduleTypeId) {
        if (moduleTypeId == null) {
            throw new ResourceValidationException("Module type id is required");
        }

        return fileConfigRepository.findByModuleTypeId(moduleTypeId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }
    
    @Transactional
    public FileConfigDTO update(Long id, FileConfigDTO dto) {

        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("File Config not found with id: " + id));

        // Validate / update GL Maintenance
        if (!fileConfig.getGlMaintenance().getId().equals(dto.getGlMaintenanceId())) {

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "GL Maintenance not found with id: " + dto.getGlMaintenanceId()));

            if (glMaintenance.getDeletedBy() != null) {
                throw new ResourceNotFoundException(
                        "GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
            }

            fileConfig.setGlMaintenance(glMaintenance);
        }

        ModuleType moduleType = fileConfig.getGlMaintenance().getModuleType();
        ModuleSession session = null;
        validateMultipleBalances(dto, moduleType);

        // Session handling
        if (Boolean.TRUE.equals(moduleType.getHasSessions())) {

            if (dto.getSessionId() == null) {
                throw new ResourceValidationException("Session is required for this module");
            }

            session = moduleSessionRepository.findById(dto.getSessionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Session not found"));

            if (!session.getModuleType().getId().equals(moduleType.getId())) {
                throw new ResourceValidationException("Session does not belong to this module");
            }

        } else {

            if (dto.getSessionId() != null) {
                throw new ResourceValidationException("This module does not support sessions");
            }
        }

        // Duplicate check INCLUDING session
        boolean exists;

        if (session != null) {
            exists = fileConfigRepository.existsByFileNameAndFileTypeAndSessionAndIdNot(
                    dto.getFileName(),
                    dto.getFileType(),
                    session,
                    id
            );
        } else {
            exists = fileConfigRepository.existsByFileNameAndFileTypeAndSessionIsNullAndIdNot(
                    dto.getFileName(),
                    dto.getFileType(),
                    id
            );
        }

        if (exists) {
            throw new DuplicateResourceException(
                    "File Config already exists for FileName: " + dto.getFileName()
                            + " and FileType: " + dto.getFileType()
            );
        }

        // Update fields
        fileConfig.setSession(session);
        fileConfig.setFileType(dto.getFileType());
        fileConfig.setSourceType(dto.getSourceType());
        fileConfig.setFileName(dto.getFileName());
        fileConfig.setFileDateFormat(dto.getFileDateFormat());
        fileConfig.setFileHasDate(dto.getFileHasDate());
        fileConfig.setFileExtension(dto.getFileExtension());
        fileConfig.setMultipleBalances(dto.getMultipleBalances() != null ? dto.getMultipleBalances() : false);
        fileConfig.setStatus(dto.getStatus());
        fileConfig.setUpdatedBy(userService.getFullNameOrEmail());

        FileConfig updated = fileConfigRepository.save(fileConfig);

        audit.log(
                "File Configs",
                AuditEventType.UPDATE,
                AuditEventStatus.SUCCESS,
                Map.of("Updating File Config ID " + id, dto),
                "Updated By " + userService.getFullNameOrEmail()
        );

        return mapToDTO(updated);
    }
        
    @Transactional
    public void delete(Long id) {
        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
            .orElseThrow(() -> new ResourceNotFoundException("File Config not found with id: " + id));
        
        audit.log("File Configs ", AuditEventType.DELETE, AuditEventStatus.SUCCESS, Map.of("Deleteing File Configs with ID:", id), "Deleted By " + userService.getFullNameOrEmail());

        fileConfigRepository.delete(fileConfig);
    }

    
    private FileConfigDTO mapToDTO(FileConfig fileConfig) {
        FileConfigDTO dto = new FileConfigDTO();
        dto.setId(fileConfig.getId());
        dto.setGlMaintenanceId(fileConfig.getGlMaintenance().getId());
        dto.setGlMaintenanceName(fileConfig.getGlMaintenance().getGlName());
        dto.setGlMaintenanceNumber(fileConfig.getGlMaintenance().getGlNumber());
        dto.setFileType(fileConfig.getFileType());
        dto.setSourceType(fileConfig.getSourceType());
        dto.setFileName(fileConfig.getFileName());
        dto.setFileDateFormat(fileConfig.getFileDateFormat());
        dto.setFileHasDate(fileConfig.getFileHasDate());
        dto.setFileExtension(fileConfig.getFileExtension());
        dto.setMultipleBalances(fileConfig.getMultipleBalances());
        dto.setStatus(fileConfig.getStatus());
        if (fileConfig.getSession() != null) {
            dto.setSessionId(fileConfig.getSession().getId());
            dto.setSessionName(fileConfig.getSession().getSessionName());
        }
        return dto;
    }

    private void validateMultipleBalances(FileConfigDTO dto, ModuleType moduleType) {
        boolean multipleBalances = Boolean.TRUE.equals(dto.getMultipleBalances());
        if (!multipleBalances) {
            return;
        }

        if (dto.getSourceType() == SourceType.SOURCE) {
            if (!Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles())) {
                throw new ResourceValidationException("Unapplicable!!!");
            }
            return;
        }

        if (dto.getSourceType() == SourceType.DESTINATION) {
            if (!Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles())) {
                throw new ResourceValidationException("Unapplicable!!!");
            }
            return;
        }

        throw new ResourceValidationException("Unapplicable");
    }
}