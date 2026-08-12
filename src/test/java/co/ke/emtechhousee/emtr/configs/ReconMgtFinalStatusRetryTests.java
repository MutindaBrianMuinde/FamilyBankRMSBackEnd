package co.ke.emtechhousee.emtr.configs;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.base.ReconEngineBaseTests;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Covers the ReconMgt-stuck-at-IN_PROGRESS bug: a broken DB connection during
 * reconciliation must still result in the row being flipped to FAILED, even if
 * the very first attempt to write that status also hits a dead connection
 * (plausible when a Postgres idle-session timeout kills the whole pool at once).
 *
 * persistFinalReconMgtStatus() is private, so it's invoked via reflection —
 * same pattern ReconEngineBaseTests uses for reconcile().
 */
@ExtendWith(MockitoExtension.class)
class ReconMgtFinalStatusRetryTests extends ReconEngineBaseTests {

    @Test
    @DisplayName("Recovers and persists FAILED after transient write failures")
    void retriesUntilWriteSucceeds() {
        doThrow(new RuntimeException("connection broken"))
                .doThrow(new RuntimeException("connection broken"))
                .doNothing()
                .when(reconMgtService)
                .saveReconMgtDetails(any(), any(), any(), any(), any(), any(), any(), any(), any());

        assertDoesNotThrow(() -> invokePersistFinalReconMgtStatus(ReconMgtStatus.FAILED));

        verify(reconMgtService, times(3))
                .saveReconMgtDetails(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Gives up after max attempts without throwing (caller/app must not crash)")
    void givesUpGracefullyAfterMaxAttempts() {
        doThrow(new RuntimeException("connection broken"))
                .when(reconMgtService)
                .saveReconMgtDetails(any(), any(), any(), any(), any(), any(), any(), any(), any());

        assertDoesNotThrow(() -> invokePersistFinalReconMgtStatus(ReconMgtStatus.FAILED));

        verify(reconMgtService, times(3))
                .saveReconMgtDetails(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Succeeds on the first attempt — no unnecessary retries")
    void noRetryWhenFirstWriteSucceeds() {
        doNothing()
                .when(reconMgtService)
                .saveReconMgtDetails(any(), any(), any(), any(), any(), any(), any(), any(), any());

        assertDoesNotThrow(() -> invokePersistFinalReconMgtStatus(ReconMgtStatus.COMPLETED));

        verify(reconMgtService, times(1))
                .saveReconMgtDetails(any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    private void invokePersistFinalReconMgtStatus(ReconMgtStatus status) {
        try {
            Method m = engine.getClass().getDeclaredMethod(
                    "persistFinalReconMgtStatus",
                    ModuleType.class,
                    List.class,
                    Date.class,
                    Instant.class,
                    ReconMgtStatus.class,
                    ModuleSession.class,
                    Map.class
            );
            m.setAccessible(true);
            m.invoke(engine,
                    defaultModuleType,
                    List.of(defaultGl),
                    new Date(),
                    Instant.now(),
                    status,
                    null,
                    Collections.<Long, Map<String, ReconMgtService.StatusAggregate>>emptyMap()
            );
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) throw re;
            if (cause instanceof Error err) throw err;
            throw new RuntimeException(cause);
        } catch (NoSuchMethodException e) {
            throw new AssertionError(
                    "persistFinalReconMgtStatus() signature has changed — update test invoker.\n" + e.getMessage(), e);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
