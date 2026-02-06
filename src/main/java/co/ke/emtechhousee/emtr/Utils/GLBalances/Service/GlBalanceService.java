package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;

import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class GlBalanceService {

    private final GLBalanceRepository glBalanceRepository;

    @Transactional
    public void saveGlBalances(List<GLBalance> glBalances) {
        if (glBalances.isEmpty()) return;

        for (GLBalance incoming : glBalances) {
            glBalanceRepository
                    .findByGlAccountAndReconDateAndSourceType(
                            incoming.getGlAccount(),
                            incoming.getReconDate(),
                            incoming.getSourceType()
                    )
                    .ifPresentOrElse(existing -> {
                        existing.setOpeningBalance(incoming.getOpeningBalance());
                        existing.setClosingBalance(incoming.getClosingBalance());
                        existing.setGlMaintenance(incoming.getGlMaintenance());
                        existing.setModuleType(incoming.getModuleType());
                        glBalanceRepository.save(existing);
                    }, () -> {
                        glBalanceRepository.save(incoming);
                    });
        }
    }
}
