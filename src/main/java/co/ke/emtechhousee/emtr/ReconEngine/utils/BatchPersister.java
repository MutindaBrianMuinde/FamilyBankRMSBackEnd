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

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class BatchPersister {

    private final TransactionsRepository transactionsRepository;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void saveBatch(List<Transactions> batch, int batchNum, int totalBatches) {
        transactionsRepository.saveAll(batch);
        entityManager.flush();
        entityManager.clear();
        log.info("✔ Batch {}/{} committed — {} records", batchNum, totalBatches, batch.size());
    }
}
