package co.ke.emtechhousee.emtr.ai.visualize;

import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SaveDashboardRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SavedDashboardDto;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.entity.SavedDashboard;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.repository.SavedDashboardRepository;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.service.SavedDashboardService;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardSpecDtos.DashboardLayout;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardSpecDtos.DashboardSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Verifies saved-dashboard CRUD is scoped to the current user (never leaks across users) and that the
 * spec round-trips through JSON serialization.
 */
class SavedDashboardServiceTests {

    private final SavedDashboardRepository repo = mock(SavedDashboardRepository.class);
    private final SavedDashboardService service = new SavedDashboardService(repo, new ObjectMapper());

    @BeforeEach
    void login() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("alice", "x", List.of()));
    }

    @AfterEach
    void logout() {
        SecurityContextHolder.clearContext();
    }

    private DashboardSpec minimalSpec() {
        return DashboardSpec.builder()
                .specVersion("1.0").title("ATM")
                .layout(DashboardLayout.builder().type("grid").columns(4).build())
                .dataBindings(List.of()).widgets(List.of())
                .build();
    }

    @Test
    void create_scopesToCurrentUser_andSerializesSpec() {
        when(repo.save(any(SavedDashboard.class))).thenAnswer(inv -> {
            SavedDashboard e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            return e;
        });

        SavedDashboardDto dto = service.create(SaveDashboardRequest.builder()
                .name("ATM Dashboard").description("desc").spec(minimalSpec()).build());

        ArgumentCaptor<SavedDashboard> captor = ArgumentCaptor.forClass(SavedDashboard.class);
        verify(repo).save(captor.capture());
        SavedDashboard saved = captor.getValue();
        assertEquals("alice", saved.getUserId());
        assertNotNull(saved.getSpecJson());
        assertTrue(saved.getSpecJson().contains("ATM"));
        assertEquals("ATM", dto.getSpec().getTitle(), "spec must round-trip back through JSON");
    }

    @Test
    void get_otherUsersDashboard_notFound() {
        UUID id = UUID.randomUUID();
        when(repo.findByIdAndUserId(id, "alice")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.get(id));
    }

    @Test
    void setFavourite_updatesFlag_scopedToUser() {
        UUID id = UUID.randomUUID();
        SavedDashboard entity = SavedDashboard.builder()
                .id(id).userId("alice").name("ATM").specJson("{\"title\":\"ATM\"}").build();
        when(repo.findByIdAndUserId(id, "alice")).thenReturn(Optional.of(entity));
        when(repo.save(any(SavedDashboard.class))).thenAnswer(inv -> inv.getArgument(0));

        SavedDashboardDto dto = service.setFavourite(id, true);

        assertTrue(entity.isFavourite());
        assertTrue(dto.isFavourite());
    }

    @Test
    void create_requiresNameAndSpec() {
        assertThrows(IllegalArgumentException.class, () -> service.create(
                SaveDashboardRequest.builder().name("  ").spec(minimalSpec()).build()));
        assertThrows(IllegalArgumentException.class, () -> service.create(
                SaveDashboardRequest.builder().name("ok").spec(null).build()));
    }
}
