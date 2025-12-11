package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;

@Service
@RequiredArgsConstructor
@Slf4j
public class SourceLocationService {

    private final SourceLocationRepository sourceLocationRepository;
    private final UserRepository userRepo;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    @Transactional
    public SourceLocationResponse createSourceLocation(SourceLocationRequest request, String createdBy) {
        log.info("Creating source location: {}", request.getSourceType());

        // Create reference to ReconFileConfig without fetching it
        FileConfig reconFileConfig = new FileConfig();
        reconFileConfig.setId(request.getReconFileConfigId());

        SourceLocation sourceLocation = SourceLocation.builder()
                .sourceType(request.getSourceType())
                .localPath(request.getLocalPath())
                .remotePath(request.getRemotePath())
                .hostname(request.getHostname())
                .port(request.getPort())
                .username(request.getUsername())
                .password(request.getPassword())
                .apiKey(request.getApiKey())
                .query(request.getQuery())
                .bodyType(request.getBodyType())
                .clientId(request.getClientId())
                .databaseType(request.getDatabaseType())
                .databaseName(request.getDatabaseName())
                .collectionName(request.getCollectionName())
                .authDatabase(request.getAuthDatabase())
                .clientSecret(request.getClientSecret())
                .httpMethod(request.getHttpMethod())
                .protocol(request.getProtocol())
                .scheduleCron(request.getScheduleCron())
                .responseFormat(request.getResponseFormat())
                .responseDataPath(request.getResponseDataPath())
                .tokenPath(request.getTokenPath())
                .authType(request.getAuthType())
                .status(request.getStatus() != null ? request.getStatus() : true)
                .createdBy(getFullNameOrEmail())
                .reconFileConfig(reconFileConfig)
                .build();

        SourceLocation saved = sourceLocationRepository.save(sourceLocation);
        return mapToResponse(saved);
    }

    @Transactional
    public SourceLocationResponse updateSourceLocation(Long id, SourceLocationRequest request, String updatedBy) {
        log.info("Updating source location with id: {}", id);

        SourceLocation sourceLocation = sourceLocationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Source location with id " + id + " not found"));

        // Create reference to ReconFileConfig without fetching it
        FileConfig reconFileConfig = new FileConfig();
        reconFileConfig.setId(request.getReconFileConfigId());

        sourceLocation.setSourceType(request.getSourceType());
        sourceLocation.setLocalPath(request.getLocalPath());
        sourceLocation.setRemotePath(request.getRemotePath());
        sourceLocation.setHostname(request.getHostname());
        sourceLocation.setPort(request.getPort());
        sourceLocation.setUsername(request.getUsername());
        sourceLocation.setPassword(request.getPassword());
        sourceLocation.setApiKey(request.getApiKey());
        sourceLocation.setQuery(request.getQuery());
        sourceLocation.setBodyType(request.getBodyType());
        sourceLocation.setClientId(request.getClientId());
        sourceLocation.setClientSecret(request.getClientSecret());
        sourceLocation.setHttpMethod(request.getHttpMethod());
        sourceLocation.setProtocol(request.getProtocol());
        sourceLocation.setResponseFormat(request.getResponseFormat());
        sourceLocation.setResponseDataPath(request.getResponseDataPath());
        sourceLocation.setScheduleCron(request.getScheduleCron());
        sourceLocation.setDatabaseType(request.getDatabaseType());
        sourceLocation.setDatabaseName(request.getDatabaseName());
        sourceLocation.setCollectionName(request.getCollectionName());
        sourceLocation.setAuthDatabase(request.getAuthDatabase());
        sourceLocation.setTokenPath(request.getTokenPath());
        sourceLocation.setAuthType(request.getAuthType());

        if (request.getStatus() != null) {
            sourceLocation.setStatus(request.getStatus());
        }
        sourceLocation.setUpdatedBy(getFullNameOrEmail());
        sourceLocation.setReconFileConfig(reconFileConfig);

        SourceLocation updated = sourceLocationRepository.save(sourceLocation);
        return mapToResponse(updated);
    }

    @Transactional(readOnly = true)
    public Page<SourceLocationResponse> getAllSourceLocations(Pageable pageable) {
        log.info("Fetching all source locations");
        return sourceLocationRepository.findAll(pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public SourceLocationResponse getSourceLocationById(Long id) {
        log.info("Fetching source location with id: {}", id);
        SourceLocation sourceLocation = sourceLocationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Source location with id " + id + " not found"));
        return mapToResponse(sourceLocation);
    }

    @Transactional(readOnly = true)
    public Page<SourceLocationResponse> searchSourceLocations(String query, Pageable pageable) {
        log.info("Searching source locations with query: {}", query);
        return sourceLocationRepository.search(query, pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public Page<SourceLocationResponse> getSourceLocationsByStatus(Boolean status, Pageable pageable) {
        log.info("Fetching source locations by status: {}", status);
        return sourceLocationRepository.findByStatus(status, pageable).map(this::mapToResponse);
    }

    @Transactional
    public void deleteSourceLocation(Long id, String deletedBy) {
        log.info("Soft deleting source location with id: {}", id);

        SourceLocation sourceLocation = sourceLocationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Source location with id " + id + " not found"));

        sourceLocation.setDeletedBy(deletedBy);
        sourceLocationRepository.delete(sourceLocation);
    }

    private SourceLocationResponse mapToResponse(SourceLocation sourceLocation) {
        return SourceLocationResponse.builder()
                .id(sourceLocation.getId())
                .sourceType(sourceLocation.getSourceType())
                .localPath(sourceLocation.getLocalPath())
                .remotePath(sourceLocation.getRemotePath())
                .hostname(sourceLocation.getHostname())
                .port(sourceLocation.getPort())
                .username(sourceLocation.getUsername())
                .apiKey(sourceLocation.getApiKey())
                .query(sourceLocation.getQuery())
                .databaseType(sourceLocation.getDatabaseType())
                .databaseName(sourceLocation.getDatabaseName())
                .collectionName(sourceLocation.getCollectionName())
                .authDatabase(sourceLocation.getAuthDatabase())
                .status(sourceLocation.getStatus())
                .createdAt(sourceLocation.getCreatedAt())
                .updatedAt(sourceLocation.getUpdatedAt())
                .createdBy(sourceLocation.getCreatedBy())
                .updatedBy(sourceLocation.getUpdatedBy())
                .reconFileConfig(mapReconFileConfigSummary(sourceLocation.getReconFileConfig()))
                .build();
    }

    private ReconFileConfigSummary mapReconFileConfigSummary(FileConfig config) {
        if (config == null) {
            return null;
        }
        return ReconFileConfigSummary.builder()
                .id(config.getId())
                .fileName(config.getFileName())
                .fileType(String.valueOf(config.getFileType()))
                .build();
    }
}