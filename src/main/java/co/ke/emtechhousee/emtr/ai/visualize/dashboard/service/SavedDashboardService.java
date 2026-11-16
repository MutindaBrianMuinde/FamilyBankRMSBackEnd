package co.ke.emtechhousee.emtr.ai.visualize.dashboard.service;

import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SaveDashboardRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SavedDashboardDto;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SavedDashboardListResponse;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.UpdateDashboardRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.entity.SavedDashboard;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.repository.SavedDashboardRepository;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardSpecDtos.DashboardSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * CRUD for per-user saved AI dashboards. Every operation is scoped to the current authenticated user —
 * a user can only list, read, update, or delete their own dashboards. The {@code DashboardSpec} is
 * stored as JSON text and (de)serialized here.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SavedDashboardService {

    private final SavedDashboardRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional
    public SavedDashboardDto create(SaveDashboardRequest request) {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Dashboard name is required");
        }
        if (request.getSpec() == null) {
            throw new IllegalArgumentException("Dashboard spec is required");
        }
        SavedDashboard entity = SavedDashboard.builder()
                .userId(currentUser())
                .name(request.getName().strip())
                .description(request.getDescription())
                .specJson(toJson(request.getSpec()))
                .build();
        SavedDashboard saved = repository.save(entity);
        log.info("Saved AI dashboard '{}' (id={}) for user {}", saved.getName(), saved.getId(), saved.getUserId());
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public SavedDashboardListResponse list(int page, int size) {
        Page<SavedDashboard> result = repository.findByUserIdOrderByUpdatedAtDesc(
                currentUser(), PageRequest.of(Math.max(0, page), size <= 0 ? 20 : size));
        List<SavedDashboardDto> dtos = result.getContent().stream().map(this::toDto).toList();
        return SavedDashboardListResponse.builder()
                .dashboards(dtos)
                .totalCount(result.getTotalElements())
                .build();
    }

    @Transactional(readOnly = true)
    public SavedDashboardDto get(UUID id) {
        return toDto(require(id));
    }

    @Transactional
    public SavedDashboardDto update(UUID id, UpdateDashboardRequest request) {
        SavedDashboard entity = require(id);
        if (request != null) {
            if (request.getName() != null && !request.getName().isBlank()) {
                entity.setName(request.getName().strip());
            }
            if (request.getDescription() != null) {
                entity.setDescription(request.getDescription());
            }
        }
        return toDto(repository.save(entity));
    }

    @Transactional
    public SavedDashboardDto setFavourite(UUID id, boolean favourite) {
        SavedDashboard entity = require(id);
        entity.setFavourite(favourite);
        return toDto(repository.save(entity));
    }

    @Transactional
    public void delete(UUID id) {
        repository.delete(require(id));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private SavedDashboard require(UUID id) {
        return repository.findByIdAndUserId(id, currentUser())
                .orElseThrow(() -> new IllegalArgumentException("Dashboard not found"));
    }

    private String currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }

    private SavedDashboardDto toDto(SavedDashboard e) {
        return SavedDashboardDto.builder()
                .id(e.getId() != null ? e.getId().toString() : null)
                .userId(e.getUserId())
                .name(e.getName())
                .description(e.getDescription())
                .spec(fromJson(e.getSpecJson()))
                .createdAt(asString(e.getCreatedAt()))
                .updatedAt(asString(e.getUpdatedAt()))
                .lastRunAt(asString(e.getLastRunAt()))
                .favourite(e.isFavourite())
                .build();
    }

    private String toJson(DashboardSpec spec) {
        try {
            return objectMapper.writeValueAsString(spec);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid dashboard spec: " + e.getMessage());
        }
    }

    private DashboardSpec fromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, DashboardSpec.class);
        } catch (Exception e) {
            log.warn("Could not deserialize stored dashboard spec: {}", e.getMessage());
            return null;
        }
    }

    private static String asString(LocalDateTime t) {
        return t == null ? null : t.toString();
    }
}
