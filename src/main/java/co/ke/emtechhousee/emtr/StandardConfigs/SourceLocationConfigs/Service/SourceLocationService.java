package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiAttribute;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiHeader;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.ApiAttributeRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.ApiHeaderRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SourceLocationService {

    private final SourceLocationRepository sourceLocationRepository;
    private final ApiHeaderRepository apiHeaderRepository;
    private final ApiAttributeRepository apiAttributeRepository;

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

                .databaseType(request.getDatabaseType())
                .databaseName(request.getDatabaseName())
                .collectionName(request.getCollectionName())

                .authDatabase(request.getAuthDatabase())
                .status(request.getStatus() != null ? request.getStatus() : true)
                .createdBy(createdBy)
                .reconFileConfig(reconFileConfig)
                .build();

        // Add API headers if source type is API
        if (request.getSourceType() == SourceType.API && request.getApiHeaders() != null) {
            request.getApiHeaders().forEach(headerReq -> {
                ApiHeader header = ApiHeader.builder()
                        .headerName(headerReq.getHeaderName())
                        .headerValue(headerReq.getHeaderValue())
                        .build();
                sourceLocation.addApiHeader(header);
            });
        }

        // Add API attributes if source type is API
        if (request.getSourceType() == SourceType.API && request.getApiAttributes() != null) {
            request.getApiAttributes().forEach(attrReq -> {
                ApiAttribute attribute = ApiAttribute.builder()
                        .attributeName(attrReq.getAttributeName())
                        .attributeValue(attrReq.getAttributeValue())
                        .type(attrReq.getType())
                        .build();
                sourceLocation.addApiAttribute(attribute);
            });
        }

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

        sourceLocation.setDatabaseType(request.getDatabaseType());
        sourceLocation.setDatabaseName(request.getDatabaseName());
        sourceLocation.setCollectionName(request.getCollectionName());
        sourceLocation.setAuthDatabase(request.getAuthDatabase());

        if (request.getStatus() != null) {
            sourceLocation.setStatus(request.getStatus());
        }
        sourceLocation.setUpdatedBy(updatedBy);
        sourceLocation.setReconFileConfig(reconFileConfig);

        // Update API headers
        if (request.getSourceType() == SourceType.API) {
            sourceLocation.getApiHeaders().clear();
            if (request.getApiHeaders() != null) {
                request.getApiHeaders().forEach(headerReq -> {
                    ApiHeader header = ApiHeader.builder()
                            .headerName(headerReq.getHeaderName())
                            .headerValue(headerReq.getHeaderValue())
                            .build();
                    sourceLocation.addApiHeader(header);
                });
            }

            // Update API attributes
            sourceLocation.getApiAttributes().clear();
            if (request.getApiAttributes() != null) {
                request.getApiAttributes().forEach(attrReq -> {
                    ApiAttribute attribute = ApiAttribute.builder()
                            .attributeName(attrReq.getAttributeName())
                            .attributeValue(attrReq.getAttributeValue())
                            .type(attrReq.getType())
                            .build();
                    sourceLocation.addApiAttribute(attribute);
                });
            }
        }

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
                .apiHeaders(sourceLocation.getApiHeaders() != null ?
                        sourceLocation.getApiHeaders().stream()
                                .map(this::mapApiHeaderResponse)
                                .collect(Collectors.toList()) : Collections.emptyList())
                .apiAttributes(sourceLocation.getApiAttributes() != null ?
                        sourceLocation.getApiAttributes().stream()
                                .map(this::mapApiAttributeResponse)
                                .collect(Collectors.toList()) : Collections.emptyList())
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

    private ApiHeaderResponse mapApiHeaderResponse(ApiHeader header) {
        return ApiHeaderResponse.builder()
                .id(header.getId())
                .headerName(header.getHeaderName())
                .headerValue(header.getHeaderValue())
                .build();
    }

    private ApiAttributeResponse mapApiAttributeResponse(ApiAttribute attribute) {
        return ApiAttributeResponse.builder()
                .id(attribute.getId())
                .attributeName(attribute.getAttributeName())
                .attributeValue(attribute.getAttributeValue())
                .type(attribute.getType())
                .build();
    }
}