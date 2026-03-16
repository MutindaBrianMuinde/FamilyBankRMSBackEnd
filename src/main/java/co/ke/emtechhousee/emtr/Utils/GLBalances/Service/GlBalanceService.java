package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;

import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class GlBalanceService {

    private final GLBalanceRepository glBalanceRepository;

    @Transactional
    public void saveGlBalances(List<GLBalance> glBalances) {
        if (glBalances.isEmpty()) return;

        for (GLBalance incoming : glBalances) {
            findExisting(incoming)
                    .ifPresentOrElse(existing -> {
                        existing.setOpeningBalance(incoming.getOpeningBalance());
                        existing.setClosingBalance(incoming.getClosingBalance());
                        existing.setGlMaintenance(incoming.getGlMaintenance());
                        existing.setModuleType(incoming.getModuleType());
                        glBalanceRepository.save(existing);
                        log.debug("Updated GLBalance id={} glAccount={} session={}",
                                existing.getId(), existing.getGlAccount(),
                                existing.getSession() != null ? existing.getSession().getSessionName() : "none");
                    }, () -> {
                        glBalanceRepository.save(incoming);
                        log.debug("Created GLBalance glAccount={} session={}",
                                incoming.getGlAccount(),
                                incoming.getSession() != null ? incoming.getSession().getSessionName() : "none");
                    });
        }
    }

    private Optional<GLBalance> findExisting(GLBalance incoming) {
        if (incoming.getSession() != null) {
            return glBalanceRepository.findByGlAccountAndReconDateAndSourceTypeAndSession(
                    incoming.getGlAccount(),
                    incoming.getReconDate(),
                    incoming.getSourceType(),
                    incoming.getSession()
            );
        }
        return glBalanceRepository.findByGlAccountAndReconDateAndSourceType(
                incoming.getGlAccount(),
                incoming.getReconDate(),
                incoming.getSourceType()
        );
    }
}