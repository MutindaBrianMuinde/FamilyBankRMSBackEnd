package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class Reconciler {
    private final ReconLockRegistry lockRegistry;
    private final ReconMgtRepo reconMgtRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final  MatchingConfigRepository matchingConfigRepository;
    private final MockService mockService;
    @PersistenceContext
    private EntityManager entityManager;

    public ReconciliationResult executeReconciliation(Long moduleTypeId, Date reconDate) {

    ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow(() -> new ResourceNotFoundException("Module Type not found"));
    long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, reconDate);
    if (!lockRegistry.tryAcquire(lockKey)) {
        throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + reconDate);
    }
        boolean reconciliationSuccess = false;
        List<GlMaintenance> validGLs = new ArrayList<>();

        try{
            String executionTs = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            log.info("Starting reconciliation for Module Type ID: {} on Date: {}", moduleTypeId, reconDate);

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                log.warn("No GLs configured for reconciliation under Module Type ID: {}", moduleTypeId);
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, reconDate);
            }
            Optional<MatchingConfig> matchingRules = matchingConfigRepository.findById(moduleTypeId);
            if (matchingRules.isEmpty()){
                log.info("No matching rule configured for Module Type ID: {}", moduleTypeId);
                return ReconciliationResult.noRulesConfigured(moduleTypeId, reconDate, executionTs);
            }
            validGLs = new ArrayList<>();
            for (GlMaintenance gl: gls){
                Optional<ReconMgt> existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate);
                if (existingRecon.isPresent() && Boolean.TRUE.equals(existingRecon.get().getStatus())){
                    log.info("Skipping GL ID: {} as it has already been reconciled for Date: {}", gl.getId(), reconDate);
                    continue;
                }
                GlMaintenance validatedGls = validateAndLoadGl(gl.getId(), moduleType);
                validGLs.add(validatedGls);
            }
            // Load data for each valid GL and perform reconciliation

            List<Transactions> coreTransactions = mockService.getCoreTips(1L, reconDate);
            List<Transactions> thirdPartyTransactions = mockService.getThirdPartyTips(1L, reconDate);

            log.info("Fetched {} core transactions and {} third-party transactions for reconciliation on Date: {}", coreTransactions.size(), thirdPartyTransactions.size(), reconDate);




        }finally {
            lockRegistry.release(Long.valueOf(lockKey));
            log.info("Reconciliation process completed for Module Type ID: {} on Date: {}", moduleTypeId, reconDate);
        }

        return null;
    }


    private GlMaintenance validateAndLoadGl(Long glId, ModuleType moduleType) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
        if (Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount())) {
            if(gl.getGlNumber() == null || gl.getGlNumber().trim().isEmpty() || gl.getStatementAccountNumber() == null || gl.getStatementAccountNumber().trim().isEmpty()) {
                return null;
            }
        }
        return gl;
    }
}
