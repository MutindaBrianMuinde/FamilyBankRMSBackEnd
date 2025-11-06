package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiAttributeRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.ApiAttributeResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.ApiAttribute;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.ApiAttributeRepository;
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
public class ApiAttributeService {

    private final ApiAttributeRepository apiAttributeRepository;
    private final SourceLocationRepository sourceLocationRepository;

    @Transactional
    public ApiAttributeResponse createApiAttribute(Long sourceLocationId, ApiAttributeRequest request) {
        log.info("Creating API attribute for source location: {}", sourceLocationId);

        SourceLocation sourceLocation = sourceLocationRepository.findById(sourceLocationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Source location not found", "SOURCE_LOCATION_NOT_FOUND"));

        ApiAttribute attribute = ApiAttribute.builder()
                .attributeName(request.getAttributeName())
                .attributeValue(request.getAttributeValue())
                .type(request.getType())
                .sourceLocation(sourceLocation)
                .build();

        ApiAttribute saved = apiAttributeRepository.save(attribute);
        return mapToResponse(saved);
    }

    @Transactional
    public ApiAttributeResponse updateApiAttribute(Long id, ApiAttributeRequest request) {
        log.info("Updating API attribute with id: {}", id);

        ApiAttribute attribute = apiAttributeRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "API attribute not found", "API_ATTRIBUTE_NOT_FOUND"));

        attribute.setAttributeName(request.getAttributeName());
        attribute.setAttributeValue(request.getAttributeValue());
        attribute.setType(request.getType());

        ApiAttribute updated = apiAttributeRepository.save(attribute);
        return mapToResponse(updated);
    }

    @Transactional(readOnly = true)
    public List<ApiAttributeResponse> getAttributesBySourceLocation(Long sourceLocationId) {
        log.info("Fetching API attributes for source location: {}", sourceLocationId);
        return apiAttributeRepository.findBySourceLocationId(sourceLocationId)
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void deleteApiAttribute(Long id) {
        log.info("Deleting API attribute with id: {}", id);

        if (!apiAttributeRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "API attribute not found", "API_ATTRIBUTE_NOT_FOUND");
        }

        apiAttributeRepository.deleteById(id);
    }

    private ApiAttributeResponse mapToResponse(ApiAttribute attribute) {
        return ApiAttributeResponse.builder()
                .id(attribute.getId())
                .attributeName(attribute.getAttributeName())
                .attributeValue(attribute.getAttributeValue())
                .type(attribute.getType())
                .build();
    }
}