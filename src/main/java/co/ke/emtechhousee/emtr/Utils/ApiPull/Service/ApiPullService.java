package co.ke.emtechhousee.emtr.Utils.ApiPull.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiAttribute;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiHeader;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.ApiAttributeRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.ApiHeaderRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.ApiPull.DTO.ApiConfigDTO;
import co.ke.emtechhousee.emtr.Utils.ApiPull.DTO.ApiPullResponse;
import co.ke.emtechhousee.emtr.Utils.ApiPull.Exceptions.ConfigurationNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import java.net.URL;
import java.net.MalformedURLException;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class ApiPullService {

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ReconFileRepository reconFileRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final ApiHeaderRepository apiHeaderRepository;
    private final ApiAttributeRepository apiAttributeRepository;
    private final WebClient.Builder webClientBuilder;
    private final FileStorageService fileStorageService;
    private final DataParsingService dataParsingService;

    public ApiPullResponse pullGLTransactions(Long glId, String date, String fileType) {
        long startTime = System.currentTimeMillis();
        log.info("--- Starting Dynamic API Pull for GL ID: {}, Date: {}, FileType: {} ---", glId, date, fileType);

        ApiConfigDTO config;
        String finalUrl = "[not built]";
        try {
            config = loadApiConfiguration(glId, fileType);
            finalUrl = injectParametersAndGetFinalUrl(config, date);
            WebClient.RequestBodySpec requestSpec = buildApiRequest(config, finalUrl);

            ApiPullResponse response = requestSpec.exchangeToMono(clientResponse -> {
                        log.info("4. Received response. Status code: {}", clientResponse.statusCode());
                        if (clientResponse.statusCode().isError()) {
                            return clientResponse.bodyToMono(String.class)
                                    .defaultIfEmpty("[empty error body]")
                                    .flatMap(errorBody -> {
                                        String errorMessage = String.format("API call failed with status %s. Response: %s", clientResponse.statusCode(), errorBody);
                                        log.error("4a. API returned error: {}", errorMessage);
                                        return Mono.error(new RuntimeException(errorMessage));
                                    });
                        }
                        return processSuccessfulResponse(clientResponse, config, glId, date, fileType, startTime);
                    })
                    .block();

            log.info("--- Dynamic API Pull for GL ID: {} completed successfully in {}ms ---", glId, System.currentTimeMillis() - startTime);
            return response;

        } catch (Exception e) {
            log.error("!!! Dynamic API Pull failed for GL ID: {}. Reason: {}", glId, e.getMessage(), e);
            long executionTime = System.currentTimeMillis() - startTime;
            return ApiPullResponse.builder()
                    .status("ERROR")
                    .glId(glId)
                    .date(date)
                    .apiUrl(finalUrl)
                    .message(e.getMessage())
                    .executionTimeMs(executionTime)
                    .build();
        }
    }

    private ApiConfigDTO loadApiConfiguration(Long glId, String fileType) {
        log.info("1. Loading configuration for GL ID: {} and FileType: {}", glId, fileType);
        GlMaintenance gl = glMaintenanceRepository.findById(glId)
                .orElseThrow(() -> new ConfigurationNotFoundException("GL Maintenance with ID " + glId + " not found."));
        log.info("1a. Found GL: {}", gl.getGlName());

        ReconFileConfig fileConfig = reconFileRepository.findByGlMaintenanceIdAndFileType(glId, fileType)
                .orElseThrow(() -> new ConfigurationNotFoundException(
                        String.format("No active File Config found for GL ID %d with fileType '%s'", glId, fileType))
                );
        log.info("1b. Found matching File Config: {}", fileConfig.getFileName());
        if (!StringUtils.hasText(fileConfig.getFileExtension())) {
            throw new ConfigurationNotFoundException("Configuration Error: 'fileExtension' is missing in ReconFileConfig ID " + fileConfig.getId());
        }
        log.info("1c. Confirmed configured file extension is: '{}'", fileConfig.getFileExtension());

        SourceLocation sl = sourceLocationRepository.findAllByReconFileConfigId(fileConfig.getId())
                .stream()
                .filter(loc -> loc.getSourceType() == SourceType.API && loc.getStatus())
                .findFirst()
                .orElseThrow(() -> new ConfigurationNotFoundException(
                        String.format("No active API Source Location configured for File Config ID %d", fileConfig.getId()))
                );
        log.info("1d. Found active API Source Location with hostname: {}", sl.getHostname());
        List<ApiHeader> headers = apiHeaderRepository.findBySourceLocationId(sl.getId());
        List<ApiAttribute> attributes = apiAttributeRepository.findBySourceLocationId(sl.getId());
        log.info("1e. Loaded {} headers and {} attributes.", headers.size(), attributes.size());
        return ApiConfigDTO.builder()
                .glMaintenance(gl).reconFileConfig(fileConfig).sourceLocation(sl)
                .headers(headers).attributes(attributes).build();
    }

    private String injectParametersAndGetFinalUrl(ApiConfigDTO config, String date) {
        log.info("2. Injecting date parameter '{}' into configuration.", date);
        SourceLocation sl = config.getSourceLocation();
        String finalUrl = sl.getHostname();
        for (ApiAttribute attr : config.getAttributes()) {
            if ("path_variable".equalsIgnoreCase(attr.getType().name())) {
                finalUrl = finalUrl.replace("{" + attr.getAttributeName() + "}", attr.getAttributeValue());
            }
        }
        finalUrl = finalUrl.replace("{date}", date);
        config.getHeaders().forEach(h -> h.setHeaderValue(h.getHeaderValue().replace("{date}", date)));
        config.getAttributes().forEach(a -> {
            if (a.getAttributeValue() != null) {
                a.setAttributeValue(a.getAttributeValue().replace("{date}", date));
            }
        });
        log.info("2a. Final URL target without query params: {}", finalUrl);
        return finalUrl;
    }
    private Mono<ApiPullResponse> processSuccessfulResponse(ClientResponse clientResponse, ApiConfigDTO config, Long glId, String date, String fileType, long startTime) {
        final String configuredExtension = config.getReconFileConfig().getFileExtension();
        return clientResponse.bodyToMono(byte[].class)
                .defaultIfEmpty(new byte[0])
                .flatMap(responseBody -> {
                    try {
                        log.info("5. Received response body ({} bytes) for FileType '{}'. Expecting format: '{}'",
                                responseBody.length, fileType, configuredExtension);
                        String savedFilePath = saveRawResponseToFile(responseBody, config);
                        int recordsFetched = dataParsingService.countRecords(responseBody, configuredExtension);
                        log.info("6. Parsed and counted {} records from the response.", recordsFetched);
                        int recordsSaved = 0;
                        log.info("7. Mapped {} transactions. (Persistence step is a placeholder)", recordsSaved);
                        long executionTime = System.currentTimeMillis() - startTime;
                        return Mono.just(ApiPullResponse.builder()
                                .status("SUCCESS")
                                .glId(glId).date(date).apiUrl(config.getSourceLocation().getHostname())
                                .savedFilePath(savedFilePath).recordsFetched(recordsFetched)
                                .recordsSaved(recordsSaved).contentType(configuredExtension)
                                .executionTimeMs(executionTime)
                                .message(String.format("Successfully pulled %d records for file type '%s'.", recordsFetched, fileType))
                                .build());
                    } catch (Exception e) {
                        log.error("Error processing successful response: {}", e.getMessage(), e);
                        return Mono.error(e);
                    }
                });
    }
    private String saveRawResponseToFile(byte[] responseBody, ApiConfigDTO config) {
        try {
            String basePath = config.getSourceLocation().getLocalPath();
            String date = new SimpleDateFormat("yyyy-MM-dd").format(new Date());
            String timestamp = new SimpleDateFormat("yyyyMMddHHmmss").format(new Date());
            ReconFileConfig fileConfig = config.getReconFileConfig();
            String baseFileName = fileConfig.getFileName().replace("{date}", date);
            String extension = fileConfig.getFileExtension();
            String finalFilename = String.format("%s_%s.%s", baseFileName, timestamp, extension);
            return fileStorageService.saveRawResponse(responseBody, basePath, finalFilename);
        } catch (Exception e) {
            log.error("Could not save the raw response file. Reason: {}", e.getMessage(), e);
            return "File save failed: " + e.getMessage();
        }
    }

    private WebClient.RequestBodySpec buildApiRequest(ApiConfigDTO config, String finalUrl) {
        log.info("3. Building WebClient request for URL: {}", finalUrl);
        SourceLocation sl = config.getSourceLocation();
        WebClient webClient = webClientBuilder.build();

        String httpMethod = sl.getHttpMethod().toUpperCase();
        WebClient.RequestHeadersSpec<?> requestSpec;

        // Create URI builder that uses the complete URL
        switch (httpMethod) {
            case "POST":
                requestSpec = webClient.post()
                        .uri(uriBuilder -> {
                            // Start with complete URL instead of just path
                            try {
                                uriBuilder = uriBuilder.scheme("http")
                                        .host(new URL(finalUrl).getHost())
                                        .path(new URL(finalUrl).getPath());
                            } catch (MalformedURLException e) {
                                throw new RuntimeException(e);
                            }
                            // Add query parameters
                            org.springframework.web.util.UriBuilder finalUriBuilder = uriBuilder;
                            config.getAttributes().stream()
                                    .filter(a -> "params".equalsIgnoreCase(a.getType().name()))
                                    .forEach(p -> finalUriBuilder.queryParam(p.getAttributeName(), p.getAttributeValue()));
                            return uriBuilder.build();
                        });
                break;
            case "PUT":
                requestSpec = webClient.put()
                        .uri(finalUrl);
                break;
            default: // GET
                requestSpec = webClient.get()
                        .uri(uriBuilder -> {
                            try {
                                URL url = new URL(finalUrl);
                                uriBuilder = uriBuilder.scheme(url.getProtocol())
                                        .host(url.getHost())
                                        .port(url.getPort() != -1 ? url.getPort() : 80)
                                        .path(url.getPath());

                                // Add query parameters
                                org.springframework.web.util.UriBuilder finalUriBuilder = uriBuilder;
                                config.getAttributes().stream()
                                        .filter(a -> "params".equalsIgnoreCase(a.getType().name()))
                                        .forEach(p -> finalUriBuilder.queryParam(p.getAttributeName(), p.getAttributeValue()));

                                return uriBuilder.build();
                            } catch (MalformedURLException e) {
                                log.error("Invalid URL format: {}", finalUrl);
                                throw new RuntimeException("Invalid URL format", e);
                            }
                        });
                break;
        }

        // Apply authentication if credentials exist
        if (StringUtils.hasText(sl.getUsername()) && StringUtils.hasText(sl.getPassword())) {
            log.info("3b. Applying Basic Auth authentication.");
            requestSpec.headers(h -> h.setBasicAuth(sl.getUsername(), sl.getPassword()));
        }

        // Add headers
        config.getHeaders().forEach(h -> requestSpec.header(h.getHeaderName(), h.getHeaderValue()));

        // Handle request body for POST/PUT
        if (requestSpec instanceof WebClient.RequestBodySpec) {
            WebClient.RequestBodySpec bodySpec = (WebClient.RequestBodySpec) requestSpec;
            config.getAttributes().stream()
                    .filter(a -> "request_body".equalsIgnoreCase(a.getType().name()))
                    .findFirst()
                    .ifPresent(bodyAttr -> {
                        bodySpec.bodyValue(bodyAttr.getAttributeValue());
                        bodySpec.contentType(MediaType.APPLICATION_JSON);
                        log.info("3c. Added request body.");
                    });
            return bodySpec;
        }

        return (WebClient.RequestBodySpec) requestSpec;
    }
}