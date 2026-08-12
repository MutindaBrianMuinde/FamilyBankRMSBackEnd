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

        validateMultipleBalances(dto, moduleType, "FILE_CONFIG_CREATION", null, dto.getFileName());

        // Handle session logic only when module requires sessions
        if (Boolean.TRUE.equals(moduleType.getHasSessions())) {

            if (dto.getSessionId() == null) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.ERROR, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                        String.format("File config creation failed: Session specification is required for this module", dto.getGlMaintenanceId()),
                        "File Config", null, "file-config-" + dto.getFileName(), (Map<String,Object>) null);

                throw new ResourceValidationException("Session is required for this module");
            }

            session = moduleSessionRepository.findById(dto.getSessionId())
                    .orElseThrow(() -> {
                        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                                String.format("File config creation failed: session with id %s not found", dto.getSessionId()),
                                "FileConfig", null, dto.getFileName(), (Map<String,Object>) null);
                        return new ResourceNotFoundException("Session not found");
                    });

            if (!session.getModuleType().getId().equals(moduleType.getId())) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                        String.format("File config creation failed: session %s does not belong to module %s", dto.getSessionId(), moduleType.getModuleName()),
                        "FileConfig", null, dto.getFileName(), (Map<String,Object>) null);
                throw new ResourceValidationException("Session does not belong to this module");
            }
        } else {

            if (dto.getSessionId() != null) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_CREATION",
                        String.format("File config creation failed: module '%s' does not support sessions", moduleType.getModuleName()),
                        "FileConfig", null, dto.getFileName(), (Map<String,Object>) null);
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

        // CREATE: full entity snapshot in metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_CREATED",
                String.format("File config '%s' created for GL '%s'", saved.getFileName(), glMaintenance.getGlName()),
                "FileConfig", "file_config_" + saved.getId(), saved.getFileName(), Map.of(
                        "fileConfigId", saved.getId(),
                        "fileName", saved.getFileName(),
                        "fileType", saved.getFileType() != null ? saved.getFileType().name() : "",
                        "sourceType", saved.getSourceType() != null ? saved.getSourceType().name() : "",
                        "fileExtension", saved.getFileExtension() != null ? saved.getFileExtension() : "",
                        "glMaintenanceId", glMaintenance.getId(),
                        "glName", glMaintenance.getGlName(),
                        "sessionId", session != null ? session.getId() : "none",
                        "status", saved.getStatus(),
                        "createdBy", saved.getCreatedBy() != null ? saved.getCreatedBy() : ""
                ));

        return mapToDTO(saved);
    }
    
    public FileConfigDTO getById(Long id) {
        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
            .orElseThrow(() -> {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_VIEW",
                        String.format("File config view failed: file config with id %s not found", id),
                        "FileConfig", "file_config_" + id, null, (Map<String,Object>) null);
                return new ResourceNotFoundException("File Config not found with id: " + id);
            });
        
        // VIEW (single): null metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_VIEWED",
                String.format("File config '%s' viewed", fileConfig.getFileName()),
                "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
        
        return mapToDTO(fileConfig);
    }
    
    public Page<FileConfigDTO> getAllFileConfigs(Pageable pageable) {
        Page<FileConfig> entityPage = fileConfigRepository.findAll(pageable);
        
        // VIEW (list): null resourceId and metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_VIEWED",
                String.format("File configs list viewed: %d records", entityPage.getTotalElements()),
                "FileConfig", null, null, (Map<String,Object>) null);
        
        return entityPage.map(this::mapToDTO);
    }

    public Page<FileConfigDTO> search(String keyword, Pageable pageable) {
        Page<FileConfig> results = fileConfigRepository.search(keyword, pageable);
        
        // VIEW (list): null resourceId and metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_VIEWED",
                String.format("File configs searched with keyword '%s': %d records", keyword, results.getTotalElements()),
                "FileConfig", null, null, (Map<String,Object>) null);

        return results.map(this::mapToDTO);
    }
    
    public List<FileConfigDTO> getByGlMaintenanceId(Long glMaintenanceId) {
        if (!glMaintenanceRepository.existsById(glMaintenanceId)) {
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_VIEW",
                    String.format("File config view failed: GL Maintenance with id %s not found", glMaintenanceId),
                    "FileConfig", null, null, (Map<String,Object>) null);
            throw new ResourceNotFoundException(
                "GL Maintenance not found with id: " + glMaintenanceId);
        }

        List<FileConfigDTO> results = fileConfigRepository.findByGlMaintenanceId(glMaintenanceId).stream()
            .map(this::mapToDTO)
            .collect(Collectors.toList());

        // VIEW (list): null resourceId and metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_VIEWED",
                String.format("File configs for GL Maintenance %s viewed: %d records", glMaintenanceId, results.size()),
                "FileConfig", null, null, (Map<String,Object>) null);

        return results;
    }

    public List<FileConfigDTO> getByModuleTypeId(Long moduleTypeId) {
        if (moduleTypeId == null) {
            throw new ResourceValidationException("Module type id is required");
        }

        List<FileConfigDTO> results = fileConfigRepository.findByModuleTypeId(moduleTypeId).stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());

        // VIEW (list): null resourceId and metadata
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_VIEWED",
                String.format("File configs for module type %s viewed: %d records", moduleTypeId, results.size()),
                "FileConfig", null, null, (Map<String,Object>) null);

        return results;
    }
    
    @Transactional
    public FileConfigDTO update(Long id, FileConfigDTO dto) {

        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
                .orElseThrow(() -> {
                    auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                            String.format("File config update failed: file config with id %s not found", id),
                            "FileConfig", "file_config_" + id, null, (Map<String,Object>) null);
                    return new ResourceNotFoundException("File Config not found with id: " + id);
                });

        // Capture BEFORE state
        FileConfig before = new FileConfig();
        before.setId(fileConfig.getId());
        before.setFileName(fileConfig.getFileName());
        before.setFileType(fileConfig.getFileType());
        before.setSourceType(fileConfig.getSourceType());
        before.setFileExtension(fileConfig.getFileExtension());
        before.setFileDateFormat(fileConfig.getFileDateFormat());
        before.setFileHasDate(fileConfig.getFileHasDate());
        before.setMultipleBalances(fileConfig.getMultipleBalances());
        before.setStatus(fileConfig.getStatus());

        // Validate / update GL Maintenance
        if (!fileConfig.getGlMaintenance().getId().equals(dto.getGlMaintenanceId())) {

            GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
                    .orElseThrow(() -> {
                        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                                String.format("File config update failed: GL Maintenance with id %s not found", dto.getGlMaintenanceId()),
                                "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
                        return new ResourceNotFoundException(
                                "GL Maintenance not found with id: " + dto.getGlMaintenanceId());
                    });

            if (glMaintenance.getDeletedBy() != null) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                        String.format("File config update failed: GL Maintenance with id %s has been deleted", dto.getGlMaintenanceId()),
                        "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
                throw new ResourceNotFoundException(
                        "GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
            }

            fileConfig.setGlMaintenance(glMaintenance);
        }

        ModuleType moduleType = fileConfig.getGlMaintenance().getModuleType();
        ModuleSession session = null;
        validateMultipleBalances(dto, moduleType, "FILE_CONFIG_UPDATE", "file_config_" + id, fileConfig.getFileName());
        if (Boolean.TRUE.equals(moduleType.getHasSessions())) {

            if (dto.getSessionId() == null) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                        String.format("File config update failed: session is required for module '%s'", moduleType.getModuleName()),
                        "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
                throw new ResourceValidationException("Session is required for this module");
            }

            session = moduleSessionRepository.findById(dto.getSessionId())
                    .orElseThrow(() -> {
                        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                                String.format("File config update failed: session with id %s not found", dto.getSessionId()),
                                "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
                        return new ResourceNotFoundException("Session not found");
                    });

            if (!session.getModuleType().getId().equals(moduleType.getId())) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                        String.format("File config update failed: session %s does not belong to module '%s'", dto.getSessionId(), moduleType.getModuleName()),
                        "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
                throw new ResourceValidationException("Session does not belong to this module");
            }

        } else {

            if (dto.getSessionId() != null) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                        String.format("File config update failed: module '%s' does not support sessions", moduleType.getModuleName()),
                        "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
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
            auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_UPDATE",
                    String.format("File config update failed: config with name '%s' and type '%s' already exists", dto.getFileName(), dto.getFileType()),
                    "FileConfig", "file_config_" + id, fileConfig.getFileName(), (Map<String,Object>) null);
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

        // Capture AFTER state
        FileConfig after = new FileConfig();
        after.setId(updated.getId());
        after.setFileName(updated.getFileName());
        after.setFileType(updated.getFileType());
        after.setSourceType(updated.getSourceType());
        after.setFileExtension(updated.getFileExtension());
        after.setFileDateFormat(updated.getFileDateFormat());
        after.setFileHasDate(updated.getFileHasDate());
        after.setMultipleBalances(updated.getMultipleBalances());
        after.setStatus(updated.getStatus());

        // UPDATE: before/after overload
        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_MODIFIED",
                String.format("File config '%s' updated", updated.getFileName()),
                "FileConfig", "file_config_" + updated.getId(), updated.getFileName(),
                before, after, (Map<String,Object>) null);

        return mapToDTO(updated);
    }
        
    @Transactional
    public void delete(Long id) {
        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
            .orElseThrow(() -> {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, "FILE_CONFIG_DELETION",
                        String.format("File config deletion failed: file config with id %s not found", id),
                        "FileConfig", "file_config_" + id, null, (Map<String,Object>) null);
                return new ResourceNotFoundException("File Config not found with id: " + id);
            });

        // DELETE: capture full state before deletion for rollback
        Map<String, Object> deletedState = new HashMap<>();
        deletedState.put("fileConfigId", fileConfig.getId());
        deletedState.put("fileName", fileConfig.getFileName());
        deletedState.put("fileType", fileConfig.getFileType() != null ? fileConfig.getFileType().name() : "");
        deletedState.put("sourceType", fileConfig.getSourceType() != null ? fileConfig.getSourceType().name() : "");
        deletedState.put("fileExtension", fileConfig.getFileExtension() != null ? fileConfig.getFileExtension() : "");
        deletedState.put("glMaintenanceId", fileConfig.getGlMaintenance().getId());
        deletedState.put("glName", fileConfig.getGlMaintenance().getGlName());
        deletedState.put("status", fileConfig.getStatus());

        String fileName = fileConfig.getFileName();
        fileConfigRepository.delete(fileConfig);

        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.INFO, AuditStatus.SUCCESS, "FILE_CONFIG_DELETED",
                String.format("File config '%s' deleted", fileName),
                "FileConfig", "file_config_" + id, fileName, deletedState);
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

    private void validateMultipleBalances(FileConfigDTO dto, ModuleType moduleType, String operation, String resourceId, String resourceName) {
        boolean multipleBalances = Boolean.TRUE.equals(dto.getMultipleBalances());
        if (!multipleBalances) {
            return;
        }

        if (dto.getSourceType() == SourceType.SOURCE) {
            if (!Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles())) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, operation,
                        String.format("File config %s failed: multiple balances not applicable for SOURCE type on module '%s'", operation.toLowerCase().replace("file_config_", ""), moduleType.getModuleName()),
                        "FileConfig", resourceId, resourceName, (Map<String,Object>) null);
                throw new ResourceValidationException("File config failed: multiple balances not applicable for SOURCE type on this module!!!");
            }
            return;
        }

        if (dto.getSourceType() == SourceType.DESTINATION) {
            if (!Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles())) {
                auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, operation,
                        String.format("File config %s failed: multiple balances not applicable for DESTINATION type on module '%s'", operation.toLowerCase().replace("file_config_", ""), moduleType.getModuleName()),
                        "FileConfig", resourceId, resourceName, (Map<String,Object>) null);
                throw new ResourceValidationException("File config failed: multiple balances not applicable for DESTINATION type on this module!!!");
            }
            return;
        }

        auditEvent.log(AuditCategory.CONFIGURATION, AuditSeverity.WARNING, AuditStatus.FAILURE, operation,
                String.format("File config %s failed: multiple balances validation failed for source type '%s'", operation.toLowerCase().replace("file_config_", ""), dto.getSourceType()),
                "FileConfig", resourceId, resourceName, (Map<String,Object>) null);
        throw new ResourceValidationException("File config failed: multiple balances validation failed for source type");
    }
}