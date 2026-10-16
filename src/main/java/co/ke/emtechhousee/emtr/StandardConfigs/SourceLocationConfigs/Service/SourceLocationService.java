package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.exceptions.custom.MailServiceException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;


@Service
@RequiredArgsConstructor
@Slf4j
public class SourceLocationService {

    private final SourceLocationRepository sourceLocationRepository;
    private final UserRepository userRepo;
    private final ApiAttributeRepository apiAttributeRepository;
    private final ApiHeaderRepository apiHeaderRepository;
    private final FileConfigRepository fileConfigRepository;
    @Value("${secret.key}")
    private  String secretHashKey;


    public String getFullNameOrEmail() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepo.findByEmail(email)
                .map(user -> user.getFirstName() + " " + user.getLastName()).orElse(email);
    }

    public String getCurrentUserEmail() {
        try {
            return SecurityContextHolder.getContext().getAuthentication().getName();
        } catch (Exception e) {
            return "SYSTEM";
        }
    }

    @Transactional
    public SourceLocationResponse createSourceLocation(SourceLocationRequest request, String createdBy) {

        // FileConfig reconFileConfig = new FileConfig();
        // reconFileConfig.setId(request.getReconFileConfigId());
   if (request.getSourceType()==SourceType.EMAIL && sourceLocationRepository.findByUsernameAndSourceType(request.getUsername(),SourceType.EMAIL).isPresent()) {
       throw new MailServiceException("Email already exists");
   }
        FileConfig reconFileConfig = fileConfigRepository.findById(request.getReconFileConfigId())
        .orElseThrow(() -> new ResourceNotFoundException(
                "FileConfig with id " + request.getReconFileConfigId() + " not found"
        ));


        SourceLocation sourceLocation = SourceLocation.builder()
                .sourceType(request.getSourceType())
                .localPath(request.getLocalPath())
                .remotePath(request.getRemotePath())
                .hostname(request.getHostname())
                .port(request.getPort())
                .username(request.getUsername())
                .password(encryptPassword(request.getPassword(),true))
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
                .responseFormat(request.getResponseFormat())
                .responseDataPath(request.getResponseDataPath())
                .tokenPath(request.getTokenPath())
                .authType(request.getAuthType())
                .targetType(request.getTargetType())
                .status(request.getStatus() != null ? request.getStatus() : true)
                .createdBy(getFullNameOrEmail())
                .createdByEmail(getCurrentUserEmail())
                .createdAt(LocalDateTime.now())
                .reconFileConfig(reconFileConfig)
                .fileNames(request.getFileNames())
                .fromEmails(request.getFromEmails())
                .dateOffsetDays(request.getDateOffsetDays())
                .renameFilesEnabled(request.getRenameFilesEnabled() != null ? request.getRenameFilesEnabled() : false)
                .postRenameMoveEnabled(request.getPostRenameMoveEnabled() != null ? request.getPostRenameMoveEnabled() : false)
                .stagingPath(request.getStagingPath())
                .build();

        SourceLocation savedSource = sourceLocationRepository.save(sourceLocation);

        if (request.getApiHeaders() != null && !request.getApiHeaders().isEmpty()) {
            List<ApiHeader> headers = request.getApiHeaders().stream()
                    .map(h -> ApiHeader.builder()
                            .headerName(h.getHeaderName())
                            .headerValue(h.getHeaderValue())
                            .sourceLocation(savedSource)
                            .build())
                    .toList();

            apiHeaderRepository.saveAll(headers);
        }

        if (request.getApiAttributes() != null && !request.getApiAttributes().isEmpty()) {
            List<ApiAttribute> attributes = request.getApiAttributes().stream()
                    .map(a -> ApiAttribute.builder()
                            .attributeName(a.getAttributeName())
                            .attributeValue(a.getAttributeValue())
                            .type(a.getType())
                            .sourceLocation(savedSource)
                            .build())
                    .toList();

            apiAttributeRepository.saveAll(attributes);
        }

        return mapToResponse(savedSource);
    }


    @Transactional
    public SourceLocationResponse updateSourceLocation(Long id, SourceLocationRequest request, String updatedBy) {

        log.info("Updating source location with id: {}", id);

        SourceLocation sourceLocation = sourceLocationRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Source location with id " + id + " not found"));

        // Reference only (no fetch)
        FileConfig reconFileConfig = new FileConfig();
        reconFileConfig.setId(request.getReconFileConfigId());

        sourceLocation.setSourceType(request.getSourceType());
        sourceLocation.setLocalPath(request.getLocalPath());
        sourceLocation.setRemotePath(request.getRemotePath());
        sourceLocation.setHostname(request.getHostname());
        sourceLocation.setPort(request.getPort());
        sourceLocation.setUsername(request.getUsername());
        sourceLocation.setPassword(encryptPassword(request.getPassword(),Boolean.TRUE));
        sourceLocation.setApiKey(request.getApiKey());
        sourceLocation.setQuery(request.getQuery());
        sourceLocation.setBodyType(request.getBodyType());
        sourceLocation.setClientId(request.getClientId());
        sourceLocation.setClientSecret(request.getClientSecret());
        sourceLocation.setHttpMethod(request.getHttpMethod());
        sourceLocation.setProtocol(request.getProtocol());
        sourceLocation.setResponseFormat(request.getResponseFormat());
        sourceLocation.setResponseDataPath(request.getResponseDataPath());
        sourceLocation.setDatabaseType(request.getDatabaseType());
        sourceLocation.setDatabaseName(request.getDatabaseName());
        sourceLocation.setCollectionName(request.getCollectionName());
        sourceLocation.setAuthDatabase(request.getAuthDatabase());
        sourceLocation.setTokenPath(request.getTokenPath());
        sourceLocation.setAuthType(request.getAuthType());
        sourceLocation.setTargetType(request.getTargetType());
        sourceLocation.setFileNames(request.getFileNames());
        sourceLocation.setFromEmails(request.getFromEmails());
        sourceLocation.setDateOffsetDays(request.getDateOffsetDays());
        sourceLocation.setRenameFilesEnabled(request.getRenameFilesEnabled() != null ? request.getRenameFilesEnabled() : false);
        sourceLocation.setPostRenameMoveEnabled(request.getPostRenameMoveEnabled() != null ? request.getPostRenameMoveEnabled() : false);
        sourceLocation.setStagingPath(request.getStagingPath());

        if (request.getStatus() != null) {
            sourceLocation.setStatus(request.getStatus());
        }

        sourceLocation.setUpdatedBy(getFullNameOrEmail());
        sourceLocation.setUpdatedByEmail(getCurrentUserEmail());
        sourceLocation.setUpdatedAt(LocalDateTime.now());
        sourceLocation.setReconFileConfig(reconFileConfig);

        SourceLocation updatedSource = sourceLocationRepository.save(sourceLocation);

    
        apiHeaderRepository.deleteBySourceLocationId(id);

        if (request.getApiHeaders() != null && !request.getApiHeaders().isEmpty()) {
            List<ApiHeader> headers = request.getApiHeaders().stream()
                    .map(h -> ApiHeader.builder()
                            .headerName(h.getHeaderName())
                            .headerValue(h.getHeaderValue())
                            .sourceLocation(updatedSource)
                            .build())
                    .toList();

            apiHeaderRepository.saveAll(headers);
        }


        apiAttributeRepository.deleteBySourceLocationId(id);

        if (request.getApiAttributes() != null && !request.getApiAttributes().isEmpty()) {
            List<ApiAttribute> attributes = request.getApiAttributes().stream()
                    .map(a -> ApiAttribute.builder()
                            .attributeName(a.getAttributeName())
                            .attributeValue(a.getAttributeValue())
                            .type(a.getType())
                            .sourceLocation(updatedSource)
                            .build())
                    .toList();

            apiAttributeRepository.saveAll(attributes);
        }

        return mapToResponse(updatedSource);
    }


    @Transactional(readOnly = true)
    public Page<SourceLocationResponse> getAllSourceLocations(Pageable pageable) {
        log.info("Fetching all source locations");
        return sourceLocationRepository.findAllWithGl(pageable).map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public SourceLocationResponse getSourceLocationById(Long id) {
        log.info("Fetching source location with id: {}", id);
        SourceLocation sourceLocation = sourceLocationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Source location with id " + id + " not found"));
        return mapToResponse(sourceLocation);
    }

    public SourceLocationResponse getSourceLocationByUsernameAndSourcweType(String email,SourceType sourceType) {
        return mapToResponse(sourceLocationRepository.findByUsernameAndSourceType(email,sourceType)
                .orElseThrow(()->new ResourceNotFoundException("Source location with email not found")));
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
    public List<SourceLocation> getSourceLocationBySourceType( SourceType sourceType){
        return sourceLocationRepository.findBySourceType(sourceType);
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
                .fileNames(sourceLocation.getFileNames())
                .password(sourceLocation.getPassword())
                .dateOffsetDays(sourceLocation.getDateOffsetDays())
                .renameFilesEnabled(sourceLocation.getRenameFilesEnabled())
                .postRenameMoveEnabled(sourceLocation.getPostRenameMoveEnabled())
                .stagingPath(sourceLocation.getStagingPath())
                .build();
    }


    private ReconFileConfigSummary mapReconFileConfigSummary(FileConfig config) {
        if (config == null) return null;

        return ReconFileConfigSummary.builder()
                .id(config.getId())
                .fileName(config.getFileName())
                .fileType(config.getFileType() != null ? config.getFileType().name() : null)
                .sourceType(config.getSourceType() != null ? config.getSourceType().name() : null)
                .glMaintenance(mapGlMaintenanceSummary(config.getGlMaintenance()))
                .hasDateFormat(config.getFileHasDate())
                .build();
    }



    private GlMaintenanceSummary mapGlMaintenanceSummary(GlMaintenance gl) {
        if (gl == null) {
            return null;
        }

        return GlMaintenanceSummary.builder()
                .id(gl.getId())
                .glNumber(gl.getGlNumber())
                .glName(gl.getGlName())
                .status(gl.getStatus())
                .build();
    }


    private String encryptPassword(String password, Boolean encrypt) {
        try {
            String secretKey = secretHashKey;
            byte[] keyBytes = HexFormat.of().parseHex(secretKey);
            SecretKeySpec keySpec = new SecretKeySpec(keyBytes, "AES");

            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");

            if (encrypt) {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec);
                byte[] encryptedBytes = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
                return Base64.getEncoder().encodeToString(encryptedBytes);
            } else {
                cipher.init(Cipher.DECRYPT_MODE, keySpec);
                byte[] decodedBytes = Base64.getDecoder().decode(password);
                return new String(cipher.doFinal(decodedBytes), StandardCharsets.UTF_8);
            }

        } catch (Exception e) {
            throw new RuntimeException("Encryption/Decryption failed", e);
        }
    }


    @Transactional(readOnly = true)
    public SourceLocation loadWithFileConfig(Long id) {
        return sourceLocationRepository.findByIdWithFileConfig(id)
                .orElseThrow(() -> new ResourceNotFoundException("SourceLocation not found: " + id));
    }

}