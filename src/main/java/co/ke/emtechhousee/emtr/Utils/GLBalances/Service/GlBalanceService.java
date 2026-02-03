package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;

import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@RequiredArgsConstructor
@Service
public class GlBalanceService {

    private final GLBalanceRepository glBalanceRepository;

    public void saveGlBalances(List<GLBalance> glBalances) {
        if (glBalances.isEmpty()) {
            return;
        }

        try {

            List<GLBalance> savedBalances = glBalanceRepository.saveAll(glBalances);

        } catch (Exception e) {

            int successCount = 0;
            for (GLBalance balance : glBalances) {
                try {
                    glBalanceRepository.save(balance);
                    successCount++;
                } catch (Exception ex) {

                }
            }

        }
    }
}
