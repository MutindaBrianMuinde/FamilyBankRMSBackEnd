package co.ke.emtechhousee.emtr.ReconEngine.queue;

import org.springframework.data.jpa.repository.JpaRepository;

public interface JobRepository extends JpaRepository<ReconciliationJob, String> {
}