package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiConfigAudit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AiConfigAuditRepository extends JpaRepository<AiConfigAudit, UUID> {

    List<AiConfigAudit> findTop100ByOrderByCreatedAtDesc();
}
