package co.ke.emtechhousee.emtr.ReconEngine.utils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconProgressTracker;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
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
    private final ReconProgressTracker reconProgressTracker;

    // The batch-save loop reports progress within this window; everything before it
    // (loading/matching) and after it (finalizing) is tracked elsewhere in the engine.
    private static final int BATCH_SAVE_PROGRESS_START = 75;
    private static final int BATCH_SAVE_PROGRESS_END = 90;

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
    public void saveAllInBatches(List<Transactions> transactions, int batchSize, Long moduleTypeId) {
        if (transactions.isEmpty()) return;
        int total = (transactions.size() + batchSize - 1) / batchSize;
        log.info("Saving {} transactions in {} batches of {}", transactions.size(), total, batchSize);

        Session session = entityManager.unwrap(org.hibernate.Session.class);

        for (int i = 0; i < transactions.size(); i += batchSize) {
            int end = Math.min(i + batchSize, transactions.size());
            List<Transactions> batch = new ArrayList<>(transactions.subList(i, end));
            int current = (i / batchSize) + 1;

//            transactionsRepository.saveAll(batch);
            for (Transactions txn : batch) {
                if (txn.getId() == null) {
                    session.persist(txn);
                } else {
                    session.update(txn);
                }
            }
            entityManager.flush();
            entityManager.clear();

            if (current % 5 == 0 || current == total) {
                log.info("Progress: {}/{} batches flushed ({} records)", current, total, end);
            }

            if (moduleTypeId != null) {
                int span = BATCH_SAVE_PROGRESS_END - BATCH_SAVE_PROGRESS_START;
                int percentage = BATCH_SAVE_PROGRESS_START + (int) Math.round((current / (double) total) * span);
                reconProgressTracker.update(moduleTypeId,
                        "Saving reconciled transactions (" + current + "/" + total + " batches)", percentage);
            }
        }
    }
}
