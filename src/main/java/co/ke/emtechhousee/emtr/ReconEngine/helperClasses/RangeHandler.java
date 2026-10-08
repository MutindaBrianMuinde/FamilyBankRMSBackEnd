package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;


import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.enums.PreConditionAction;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconProgressTracker;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconciliationEngine;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.exceptions.dto.FileMissChoiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@RequiredArgsConstructor
@Service
public class RangeHandler {

    private final ReconciliationEngine reconciliationEngine;
    private static final Set<ReconType> RANGE_RECON_SUPPORTED_TYPES = Set.of(ReconType.HR, ReconType.FINANCE,ReconType.UTILITIES);
    private final ModuleTypeRepo moduleTypeRepo;
    private final ModuleSessionRepository moduleSessionRepository;
    private final ReconProgressTracker reconProgressTracker;
    private final ReconHelperMethods helperMethods;

    public ResponseEntity<?> executeDate(Long moduleTypeId, String reconDate, Long sessionId, boolean proceedOnFileMiss, boolean proceedOnDateMismatch) throws Exception {
        return reconciliationEngine.executeReconciliation(moduleTypeId, reconDate, sessionId, proceedOnFileMiss, proceedOnDateMismatch);
    }

    public ResponseEntity<?> executeRange(ReconRequestDto reconRequest) throws Exception {
        Long moduleTypeId        = reconRequest.getModuleTypeId();
        Long sessionId           = reconRequest.getSessionId();
        boolean proceedOnFileMiss = Boolean.TRUE.equals(reconRequest.getProceedOnFileMiss());
        boolean proceedOnDateMismatch = Boolean.TRUE.equals(reconRequest.getProceedOnDateMismatch());
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow(() -> new ResourceNotFoundException("Module type not found: " + moduleTypeId));
        if (!moduleType.getReconType().supportsDateRange()) {
            throw new ResourceValidationException("Range reconciliation feature currently only supports " +
                    ReconType.dateRangeSupportedTypes().stream().map(Enum::name).collect(Collectors.joining(", ")) +
                    " modules, coming soon for other modules");
        }
        List<String> dates = stageDates(reconRequest.getStartDate(), reconRequest.getEndDate());
        ModuleSession session = sessionId != null ? moduleSessionRepository.findById(sessionId).orElse(null) : null;
        log.info("Executing range reconciliation for moduleTypeId: {}, sessionId: {}, Start date: {}", moduleTypeId, sessionId, reconRequest.getStartDate());

        EntityResponse<?> preConditionCheck = helperMethods.validatePreconditions(
                helperMethods.parseReconDate(reconRequest.getStartDate()), moduleType, session, PreConditionAction.RECON);
        if (preConditionCheck != null) {
            return ResponseEntity.status(preConditionCheck.getStatusCode()).body(preConditionCheck);
        }

        reconProgressTracker.beginRange(moduleTypeId, dates.size());
        try {
            ResponseEntity<?> lastResponse = null;
            for (int i = 0; i < dates.size(); i++) {
                reconProgressTracker.advanceRangeDate(moduleTypeId, i);
                ResponseEntity<?> response;
                try {
                    response = reconciliationEngine.executeReconciliation(moduleTypeId, dates.get(i), sessionId, proceedOnFileMiss, proceedOnDateMismatch);
                } catch (FileMissChoiceException fmce) {
                    return buildFileMissResponse(fmce);
                }

                if (response.getStatusCode().value() == 202) {
                    // Paused for a date-mismatch decision — stop the range here. The frontend
                    // resolves this single date via /date-decision, then must re-submit the
                    // range for the remaining dates; range-level resume isn't supported.
                    return response;
                }
                lastResponse = response;
            }

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("status", "RANGE_RECON_COMPLETED");
            summary.put("processedDates", dates);
            summary.put("totalDates", dates.size());
            summary.put("message", "Date-range reconciliation completed successfully for all " + dates.size() + " date(s).");
            return ResponseEntity.ok(summary);
        } finally {
            reconProgressTracker.endRange(moduleTypeId);
        }
    }

    private List<String> stageDates(String start, String end) {
        LocalDate startDate = LocalDate.parse(start);
        LocalDate endDate = LocalDate.parse(end);

        if (endDate.isBefore(startDate)){
            throw new ResourceValidationException("Start date cannot be after end date");
        }

        List<String> dates = new ArrayList<>();
        LocalDate current = startDate;
        while(!current.isAfter(endDate)) {
            dates.add(current.toString());
            current = current.plusDays(1);
        }
        return dates;
    }




    public ResponseEntity<?> buildFileMissResponse(FileMissChoiceException fmce) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status",       "FILE_MISSING_ACTION_REQUIRED");
        body.put("missingCount", fmce.getMissingFiles().size());
        body.put("missingFiles", fmce.getMissingFiles().stream()
                .map(m -> {
                    Map<String, Object> info = new LinkedHashMap<>();
                    info.put("missingFile", m.fileName());
                    info.put("glMaintenanceId", m.glMaintenanceId());
                    info.put("glName", m.glName());
                    return info;
                })
                .toList());
        body.put("message", fmce.getMessage());
        body.put("actions", Map.of(
                "investigate", "Cancel and investigate the missing files listed above.",
                "proceed",     "Re-submit with proceedOnFileMiss=true to continue without the missing files."
        ));
        return ResponseEntity.accepted().body(body);
    }
}
