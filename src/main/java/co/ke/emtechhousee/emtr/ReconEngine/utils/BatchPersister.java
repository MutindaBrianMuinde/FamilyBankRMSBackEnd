package co.ke.emtechhousee.emtr.ReconEngine.utils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class BatchPersister {

    private final TransactionsRepository transactionsRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public void saveBatch(List<Transactions> batch, int batchNum, int totalBatches) {
        transactionsRepository.saveAll(batch);
        entityManager.flush();
        entityManager.clear();
        log.info("✔ Batch {}/{} committed — {} records", batchNum, totalBatches, batch.size());
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveAllInBatches(List<Transactions> transactions, int batchSize) {
        if (transactions.isEmpty()) return;

        int total = (transactions.size() + batchSize - 1) / batchSize;
        log.info("Saving {} transactions in {} batches of {}", transactions.size(), total, batchSize);

        for (int i = 0; i < transactions.size(); i += batchSize) {
            int end = Math.min(i + batchSize, transactions.size());
            List<Transactions> batch = new ArrayList<>(transactions.subList(i, end));
            int current = (i / batchSize) + 1;

            transactionsRepository.saveAll(batch);
            entityManager.flush();
            entityManager.clear();

            if (current % 5 == 0 || current == total) {
                log.info("Progress: {}/{} batches flushed ({} records)", current, total, end);
            }
        }
    }
}
