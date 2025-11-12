package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.service;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.repository.MatchingRuleConfigRepository;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;


import java.util.List;

@Service
@RequiredArgsConstructor
public class MatchingRuleConfigService {
    
    private final MatchingRuleConfigRepository matchingRuleConfigRepository;
    private final MatchingConfigRepository matchingConfigRepository;
    private final UserRepository userRepo;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email).map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }
    
    @Transactional
    public MatchingRuleConfig createMatchingRuleConfig(MatchingRuleConfigRequestDTO requestDTO) {
        // Validate Matching Config exists
        MatchingConfig matchingConfig = matchingConfigRepository.findById(requestDTO.getMatchingConfigId())
                .orElseThrow(() -> new ResourceNotFoundException("Matching Config not found with id: " + requestDTO.getMatchingConfigId()));
        
        // Check if matching rule name already exists for this matching config
        if (matchingRuleConfigRepository.existsByMatchingRuleNameAndMatchingConfigId(
                requestDTO.getMatchingRuleName(), requestDTO.getMatchingConfigId())) {
            throw new ResourceValidationException("Matching Rule Config with name '" + requestDTO.getMatchingRuleName() + 
                    "' already exists for this Matching Config");
        }
        
        // Validate that sourceAColumns and sourceBColumns are not empty
        if (requestDTO.getSourceAColumns() == null || requestDTO.getSourceAColumns().isEmpty()) {
            throw new ResourceValidationException("Source A Columns cannot be empty");
        }
        if (requestDTO.getSourceBColumns() == null || requestDTO.getSourceBColumns().isEmpty()) {
            throw new ResourceValidationException("Source B Columns cannot be empty");
        }
        
        // Validate that both source columns have the same size
        if (requestDTO.getSourceAColumns().size() != requestDTO.getSourceBColumns().size()) {
            throw new ResourceValidationException("Source A and Source B must have the same number of columns");
        }
        
        MatchingRuleConfig matchingRuleConfig = new MatchingRuleConfig();
        matchingRuleConfig.setMatchingConfig(matchingConfig);
        matchingRuleConfig.setMatchingRuleName(requestDTO.getMatchingRuleName());
        matchingRuleConfig.setSourceAColumns(requestDTO.getSourceAColumns());
        matchingRuleConfig.setSourceBColumns(requestDTO.getSourceBColumns());
        matchingRuleConfig.setTolerance(requestDTO.getTolerance());
        matchingRuleConfig.setPriority(requestDTO.getPriority());
        matchingRuleConfig.setStatus(requestDTO.getStatus() != null ? requestDTO.getStatus() : true);
        matchingRuleConfig.setCreatedBy(getFullNameOrEmail());
        
        return matchingRuleConfigRepository.save(matchingRuleConfig);
    }
    
    @Transactional(readOnly = true)
    public List<MatchingRuleConfig> getAllMatchingRuleConfigs() {
        return matchingRuleConfigRepository.findAll();
    }
    
    @Transactional(readOnly = true)
    public List<MatchingRuleConfig> getActiveMatchingRuleConfigs() {
        return matchingRuleConfigRepository.findByStatus(true);
    }
    
    @Transactional(readOnly = true)
    public MatchingRuleConfig getMatchingRuleConfigById(Long id) {
        return matchingRuleConfigRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Matching Rule Config not found with id: " + id));
    }
    
    @Transactional(readOnly = true)
    public List<MatchingRuleConfig> getMatchingRuleConfigsByMatchingConfigId(Long matchingConfigId) {
        return matchingRuleConfigRepository.findByMatchingConfigId(matchingConfigId);
    }
    
    @Transactional(readOnly = true)
    public List<MatchingRuleConfig> getActiveMatchingRuleConfigsByMatchingConfigId(Long matchingConfigId) {
        return matchingRuleConfigRepository.findByMatchingConfigIdAndStatus(matchingConfigId, true);
    }
    
    @Transactional(readOnly = true)
    public List<MatchingRuleConfig> getMatchingRuleConfigsByMatchingConfigIdOrderedByPriority(Long matchingConfigId) {
        return matchingRuleConfigRepository.findByMatchingConfigIdOrderByPriorityAsc(matchingConfigId);
    }
    
    @Transactional
    public MatchingRuleConfig updateMatchingRuleConfig(Long id, MatchingRuleConfigRequestDTO requestDTO) {
        MatchingRuleConfig matchingRuleConfig = getMatchingRuleConfigById(id);
        
        // Validate Matching Config exists if it's being updated
        if (requestDTO.getMatchingConfigId() != null && 
            !requestDTO.getMatchingConfigId().equals(matchingRuleConfig.getMatchingConfig().getId())) {
            MatchingConfig matchingConfig = matchingConfigRepository.findById(requestDTO.getMatchingConfigId())
                    .orElseThrow(() -> new ResourceNotFoundException("Matching Config not found with id: " + requestDTO.getMatchingConfigId()));
            matchingRuleConfig.setMatchingConfig(matchingConfig);
        }
        
        if (requestDTO.getMatchingRuleName() != null) {
            matchingRuleConfig.setMatchingRuleName(requestDTO.getMatchingRuleName());
        }
        
        if (requestDTO.getSourceAColumns() != null) {
            if (requestDTO.getSourceAColumns().isEmpty()) {
                throw new ResourceValidationException("Source A Columns cannot be empty");
            }
            matchingRuleConfig.setSourceAColumns(requestDTO.getSourceAColumns());
        }
        
        if (requestDTO.getSourceBColumns() != null) {
            if (requestDTO.getSourceBColumns().isEmpty()) {
                throw new ResourceValidationException("Source B Columns cannot be empty");
            }
            matchingRuleConfig.setSourceBColumns(requestDTO.getSourceBColumns());
        }
        
        // Validate that both source columns have the same size after updates
        if (matchingRuleConfig.getSourceAColumns().size() != matchingRuleConfig.getSourceBColumns().size()) {
            throw new ResourceValidationException("Source A and Source B must have the same number of columns");
        }
        
        if (requestDTO.getTolerance() != null) {
            matchingRuleConfig.setTolerance(requestDTO.getTolerance());
        }
        if (requestDTO.getPriority() != null) {
            matchingRuleConfig.setPriority(requestDTO.getPriority());
        }
        if (requestDTO.getStatus() != null) {
            matchingRuleConfig.setStatus(requestDTO.getStatus());
        }
       
        matchingRuleConfig.setUpdatedBy(getFullNameOrEmail());
       
        
        return matchingRuleConfigRepository.save(matchingRuleConfig);
    }
    
    @Transactional
    public void deleteMatchingRuleConfig(Long id) {
        MatchingRuleConfig matchingRuleConfig = getMatchingRuleConfigById(id);
        matchingRuleConfig.setStatus(false);
        matchingRuleConfig.setDeletedBy(getFullNameOrEmail());
        matchingRuleConfigRepository.save(matchingRuleConfig);
    }
    
    @Transactional
    public void hardDeleteMatchingRuleConfig(Long id) {
        if (!matchingRuleConfigRepository.existsById(id)) {
            throw new ResourceNotFoundException("Matching Rule Config not found with id: " + id);
        }
        matchingRuleConfigRepository.deleteById(id);
    }
    
    @Transactional(readOnly = true)
    public Integer getNextPriority(Long matchingConfigId) {
        Integer maxPriority = matchingRuleConfigRepository.findMaxPriorityByMatchingConfigId(matchingConfigId);
        return (maxPriority != null) ? maxPriority + 1 : 1;
    }
}