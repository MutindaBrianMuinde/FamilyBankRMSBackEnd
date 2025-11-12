package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;


import java.util.List;

@Service
@RequiredArgsConstructor
public class MatchingConfigService {
    
    private final MatchingConfigRepository matchingConfigRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final UserRepository userRepo;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email).map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    
    @Transactional
    public MatchingConfig createMatchingConfig(MatchingConfigRequestDTO requestDTO) {
    
        // Validate GL Maintenance exists
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(requestDTO.getGlMaintenanceId())
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + requestDTO.getGlMaintenanceId()));
        
        // Check if matching config name already exists
        if (matchingConfigRepository.existsByMatchingConfigName(requestDTO.getMatchingConfigName())) {
            throw new ResourceValidationException("Matching Config with name '" + requestDTO.getMatchingConfigName() + "' already exists");
        }
        
        MatchingConfig matchingConfig = new MatchingConfig();
        matchingConfig.setMatchingConfigName(requestDTO.getMatchingConfigName());
        matchingConfig.setSourceA(requestDTO.getSourceA());
        matchingConfig.setSourceB(requestDTO.getSourceB());
        matchingConfig.setGlMaintenance(glMaintenance);
        matchingConfig.setStatus(requestDTO.getStatus() != null ? requestDTO.getStatus() : true);
        matchingConfig.setCreatedBy(getFullNameOrEmail());
        
        return matchingConfigRepository.save(matchingConfig);
    }
    
    @Transactional(readOnly = true)
    public List<MatchingConfig> getAllMatchingConfigs() {
        return matchingConfigRepository.findAll();
    }
    
    @Transactional(readOnly = true)
    public List<MatchingConfig> getActiveMatchingConfigs() {
        return matchingConfigRepository.findByStatus(true);
    }
    
    @Transactional(readOnly = true)
    public MatchingConfig getMatchingConfigById(Long id) {
        return matchingConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching Config not found with id: " + id));
    }
    
    @Transactional(readOnly = true)
    public List<MatchingConfig> getMatchingConfigsByGlMaintenanceId(Long glMaintenanceId) {
        return matchingConfigRepository.findByGlMaintenanceId(glMaintenanceId);
    }
    
    @Transactional
    public MatchingConfig updateMatchingConfig(Long id, MatchingConfigRequestDTO requestDTO) {
        MatchingConfig matchingConfig = getMatchingConfigById(id);
        
        // Validate GL Maintenance exists if it's being updated
        if (requestDTO.getGlMaintenanceId() != null && 
            !requestDTO.getGlMaintenanceId().equals(matchingConfig.getGlMaintenance().getId())) {
            GlMaintenance glMaintenance = glMaintenanceRepository.findById(requestDTO.getGlMaintenanceId())
                    .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found with id: " + requestDTO.getGlMaintenanceId()));
            matchingConfig.setGlMaintenance(glMaintenance);
        }
        
        if (requestDTO.getMatchingConfigName() != null) {
            matchingConfig.setMatchingConfigName(requestDTO.getMatchingConfigName());
        }
        if (requestDTO.getSourceA() != null) {
            matchingConfig.setSourceA(requestDTO.getSourceA());
        }
        if (requestDTO.getSourceB() != null) {
            matchingConfig.setSourceB(requestDTO.getSourceB());
        }
        if (requestDTO.getStatus() != null) {
            matchingConfig.setStatus(requestDTO.getStatus());
        }
       
        matchingConfig.setUpdatedBy(getFullNameOrEmail());
        
        
        return matchingConfigRepository.save(matchingConfig);
    }
    
    @Transactional
    public void deleteMatchingConfig(Long id) {
        MatchingConfig matchingConfig = getMatchingConfigById(id);
        matchingConfig.setStatus(false);
        matchingConfig.setDeletedBy(getFullNameOrEmail());
        matchingConfigRepository.save(matchingConfig);
    }
    
    @Transactional
    public void hardDeleteMatchingConfig(Long id) {
        if (!matchingConfigRepository.existsById(id)) {
            throw new ResourceNotFoundException("Matching Config not found with id: " + id);
        }
        matchingConfigRepository.deleteById(id);
    }
}