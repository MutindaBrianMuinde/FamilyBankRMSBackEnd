package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;

import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

@RequiredArgsConstructor
@Service
@Slf4j
public class GlBalanceService {

    private final GLBalanceRepository glBalanceRepository;

    public void saveGlBalances(List<GLBalance> glBalances) {
        if (glBalances.isEmpty()) {
            return;
        }

        try {

            List<GLBalance> savedBalances = glBalanceRepository.saveAll(glBalances);

        } catch (Exception e) {
            log.info("Stack trace [1]");
            e.printStackTrace();
            int successCount = 0;
            for (GLBalance balance : glBalances) {
                try {
                    glBalanceRepository.save(balance);
                    successCount++;
                } catch (Exception ex) {
                    log.info("Stack trace [2]");
                    e.printStackTrace();
                }
            }

        }
    }
}
