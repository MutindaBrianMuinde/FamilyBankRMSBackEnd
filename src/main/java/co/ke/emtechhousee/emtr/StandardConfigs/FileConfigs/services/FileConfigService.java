package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.dto.FileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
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
    private final UserRepository userRepo;
    private final AuditTrailProvider audit;

    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }
    
    @Transactional
    public FileConfigDTO create(FileConfigDTO dto) {
        // Validate GL Maintenance exists and is not deleted
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "GL Maintenance not found with id: " + dto.getGlMaintenanceId()));
        
        if (glMaintenance.getDeletedBy() != null) {
            throw new ResourceNotFoundException(
                "GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
        }
        
        FileConfig fileConfig = new FileConfig();
        fileConfig.setGlMaintenance(glMaintenance);  // Set the entity, not the ID
        fileConfig.setFileType(dto.getFileType());
        fileConfig.setSourceType(dto.getSourceType());
        fileConfig.setFileName(dto.getFileName());
        fileConfig.setFileDateFormat(dto.getFileDateFormat());
        fileConfig.setFileExtension(dto.getFileExtension());
        fileConfig.setStatus(dto.getStatus() != null ? dto.getStatus() : true);
        fileConfig.setCreatedBy(getFullNameOrEmail());
        
        FileConfig saved = fileConfigRepository.save(fileConfig);
        audit.log("File Configs ", AuditEventType.CREATE, AuditEventStatus.SUCCESS, Map.of("Creating File Configs " , dto), "Created By " + getFullNameOrEmail());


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
        audit.log("File Configs ", AuditEventType.READ, AuditEventStatus.SUCCESS, Map.of("Searching File Configs " , keyword), "Searched By " + getFullNameOrEmail());

        return results.map(this::mapToDTO);
    }
    
    public List<FileConfigDTO> getByGlMaintenanceId(Long glMaintenanceId) {
        // Validate GL Maintenance exists
        if (!glMaintenanceRepository.existsById(glMaintenanceId)) {
            throw new ResourceNotFoundException(
                "GL Maintenance not found with id: " + glMaintenanceId);
        }
        
        return fileConfigRepository.findByGlMaintenanceId(glMaintenanceId).stream()
            .map(this::mapToDTO)
            .collect(Collectors.toList());
    }
    
    @Transactional
    public FileConfigDTO update(Long id, FileConfigDTO dto) {
        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
            .orElseThrow(() -> new ResourceNotFoundException("File Config not found with id: " + id));
        
        // Validate GL Maintenance if changed
        if (!fileConfig.getGlMaintenance().getId().equals(dto.getGlMaintenanceId())) {
            GlMaintenance glMaintenance = glMaintenanceRepository.findById(dto.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException(
                    "GL Maintenance not found with id: " + dto.getGlMaintenanceId()));
            
            if (glMaintenance.getDeletedBy() != null) {
                throw new ResourceNotFoundException(
                    "GL Maintenance with id " + dto.getGlMaintenanceId() + " has been deleted");
            }

            fileConfig.setGlMaintenance(glMaintenance);  // Set the entity, not the ID
        }
        
        fileConfig.setFileType(dto.getFileType());
        fileConfig.setSourceType(dto.getSourceType());
        fileConfig.setFileName(dto.getFileName());
        fileConfig.setFileDateFormat(dto.getFileDateFormat());
        fileConfig.setFileExtension(dto.getFileExtension());
        fileConfig.setStatus(dto.getStatus());
        fileConfig.setUpdatedBy(getFullNameOrEmail());
        
        FileConfig updated = fileConfigRepository.save(fileConfig);
        audit.log("File Configs ", AuditEventType.UPDATE, AuditEventStatus.SUCCESS, Map.of("Updating Matching Configs with ID " + id + " to ", dto), "Updated By " + getFullNameOrEmail());

        return mapToDTO(updated);
    }
    
    @Transactional
    public void delete(Long id) {
        FileConfig fileConfig = fileConfigRepository.findByIdAndNotDeleted(id)
            .orElseThrow(() -> new ResourceNotFoundException("File Config not found with id: " + id));
        
        // Soft delete
        fileConfig.setDeletedBy(getFullNameOrEmail());
        fileConfig.setUpdatedAt(LocalDateTime.now());
        audit.log("File Configs ", AuditEventType.DELETE, AuditEventStatus.SUCCESS, Map.of("Deleteing File Configs with ID:", id), "Deleted By " + getFullNameOrEmail());

        fileConfigRepository.save(fileConfig);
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
        dto.setFileExtension(fileConfig.getFileExtension());
        dto.setStatus(fileConfig.getStatus());
        return dto;
    }
}