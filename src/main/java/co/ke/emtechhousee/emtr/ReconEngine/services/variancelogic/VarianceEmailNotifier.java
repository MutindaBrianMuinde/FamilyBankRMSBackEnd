package co.ke.emtechhousee.emtr.ReconEngine.services.variancelogic;

import co.ke.emtechhousee.emtr.MailComponent.BaseMailService;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.OutstandingVarianceTracker;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class VarianceEmailNotifier {

    private final ReconBranchesRepository reconBranchesRepository;
    private final BaseMailService baseMailService;

    @Async
    public void sendVarianceAlerts(List<OutstandingVarianceTracker> trackers) {
        for (OutstandingVarianceTracker tracker : trackers) {
            try {
                BigDecimal netVariance = tracker.getNetVariance();
                if (netVariance == null || netVariance.compareTo(BigDecimal.ZERO) == 0) {
                    continue;
                }

                String branchCode = tracker.getBranch();
                if (branchCode == null || branchCode.isBlank()) {
                    continue;
                }

                Optional<ReconBranches> branchOpt = reconBranchesRepository.findByBranchCode(branchCode);
                if (branchOpt.isEmpty()) {
                    continue;
                }

                ReconBranches branch = branchOpt.get();
                String email = branch.getBranchEmail();
                if (email == null || email.isBlank()) {
                    continue;
                }

                String glNumber = tracker.getGlMaintenance() != null ? tracker.getGlMaintenance().getGlNumber() : "";
                String reconDate = tracker.getReconDate() != null
                        ? new SimpleDateFormat("yyyy-MM-dd").format(tracker.getReconDate())
                        : "";

                Map<String, String> vars = new LinkedHashMap<>();
                vars.put("branch", branch.getName() + " (" + branchCode + ")");
                vars.put("currency", tracker.getCurrency() != null ? tracker.getCurrency() : "");
                vars.put("glNumber", glNumber);
                vars.put("sourceClosing", tracker.getSourceClosingBalance() != null ? tracker.getSourceClosingBalance().toPlainString() : "");
                vars.put("destinationClosing", tracker.getDestinationClosingBalance() != null ? tracker.getDestinationClosingBalance().toPlainString() : "");
                vars.put("netVariance", netVariance.toPlainString());
                vars.put("reconDate", reconDate);

                NotificationType type = NotificationType.BRANCH_VARIANCE_ALERT;
                baseMailService.sendEmailFormatted(email, type.getSubject(), type.buildContent(vars), type);

            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}
