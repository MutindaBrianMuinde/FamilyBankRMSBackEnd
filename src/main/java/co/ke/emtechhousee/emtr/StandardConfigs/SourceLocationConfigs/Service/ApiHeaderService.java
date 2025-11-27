package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiHeaderRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiHeaderResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiHeader;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.ApiHeaderRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ApiHeaderService {

    private final ApiHeaderRepository apiHeaderRepository;
    private final SourceLocationRepository sourceLocationRepository;

    @Transactional
    public ApiHeaderResponse createApiHeader(ApiHeaderRequest request) {
        log.info("Creating API header for source location: {}", request.getSourceLocationId());

        SourceLocation sourceLocation = sourceLocationRepository.findById(request.getSourceLocationId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Source location not found", "SOURCE_LOCATION_NOT_FOUND"));

        ApiHeader header = ApiHeader.builder()
                .headerName(request.getHeaderName())
                .headerValue(request.getHeaderValue())
                .sourceLocation(sourceLocation)
                .build();

        ApiHeader saved = apiHeaderRepository.save(header);
        return mapToResponse(saved);
    }

    @Transactional
    public ApiHeaderResponse updateApiHeader(Long id, ApiHeaderRequest request) {
        log.info("Updating API header with id: {}", id);

        ApiHeader header = apiHeaderRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "API header not found", "API_HEADER_NOT_FOUND"));

        header.setHeaderName(request.getHeaderName());
        header.setHeaderValue(request.getHeaderValue());

        if (request.getSourceLocationId() != null &&
                !request.getSourceLocationId().equals(header.getSourceLocation().getId())) {
            SourceLocation newSource = sourceLocationRepository.findById(request.getSourceLocationId())
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "New Source location not found", "SOURCE_LOCATION_NOT_FOUND"));
            header.setSourceLocation(newSource);
        }

        ApiHeader updated = apiHeaderRepository.save(header);
        return mapToResponse(updated);
    }

    @Transactional(readOnly = true)
    public List<ApiHeaderResponse> getHeadersBySourceLocation(Long sourceLocationId) {
        log.info("Fetching API headers for source location: {}", sourceLocationId);
        return apiHeaderRepository.findBySourceLocationId(sourceLocationId)
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ApiHeaderResponse getHeaderById(Long id) {
        return apiHeaderRepository.findById(id)
                .map(this::mapToResponse)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "API header not found", "API_HEADER_NOT_FOUND"));
    }

    @Transactional
    public void deleteApiHeader(Long id) {
        log.info("Deleting API header with id: {}", id);

        if (!apiHeaderRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "API header not found", "API_HEADER_NOT_FOUND");
        }

        apiHeaderRepository.deleteById(id);
    }

    private ApiHeaderResponse mapToResponse(ApiHeader header) {
        return ApiHeaderResponse.builder()
                .id(header.getId())
                .headerName(header.getHeaderName())
                .headerValue(header.getHeaderValue())
                .sourceLocationId(header.getSourceLocation() != null ? header.getSourceLocation().getId() : null)
                .build();
    }
}