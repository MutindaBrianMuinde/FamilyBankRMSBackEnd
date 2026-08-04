package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.controller;

import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.SeedSerialTrackerRequest;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.models.SerialTracker;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.repositories.SerialTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SerialTrackerService {

    private final SerialTrackerRepository serialTrackerRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private final ModuleSessionRepository moduleSessionRepository;

    public SerialTracker upsert(SeedSerialTrackerRequest req) {
        ModuleType moduleType = moduleTypeRepository.findById(req.getModuleTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found: " + req.getModuleTypeId()));
        ModuleSession session = moduleSessionRepository.findById(req.getSessionId())
                .orElseThrow(() -> new ResourceNotFoundException("Session not found: " + req.getSessionId()));

        LocalDate ld = LocalDate.parse(req.getReconDate());
        Date reconDate = Date.from(ld.atStartOfDay(ZoneId.systemDefault()).toInstant());

        BigDecimal rounded = req.getClosingRunningBalance() == null ? null : req.getClosingRunningBalance().setScale(2, BigDecimal.ROUND_HALF_UP);

        Optional<SerialTracker> existing = serialTrackerRepository.findByModuleTypeAndSessionOrderAndReconDate(moduleType, session.getSessionOrder(), reconDate);
        SerialTracker tracker = existing.orElseGet(() -> SerialTracker.builder()
                .moduleType(moduleType)
                .session(session)
                .reconDate(reconDate)
                .build());

        tracker.setBoundaryTranId(req.getBoundaryTranId());
        tracker.setClosingRunningBalance(rounded);

        SerialTracker saved = serialTrackerRepository.save(tracker);
        log.info("SerialTracker upserted: moduleType={}, session={}, date={}, tranId={}, balance={}",
                moduleType.getId(), session.getSessionName(), req.getReconDate(), saved.getBoundaryTranId(), saved.getClosingRunningBalance());
        return saved;
    }

    public Optional<SerialTracker> getCurrent(Long moduleTypeId, Long sessionId, String reconDateStr) {
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("ModuleType not found: " + moduleTypeId));
        ModuleSession session = moduleSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Session not found: " + sessionId));
        LocalDate ld = LocalDate.parse(reconDateStr);
        Date reconDate = Date.from(ld.atStartOfDay(ZoneId.systemDefault()).toInstant());
        return serialTrackerRepository.findByModuleTypeAndSessionOrderAndReconDate(moduleType, session.getSessionOrder(), reconDate);
    }
}
