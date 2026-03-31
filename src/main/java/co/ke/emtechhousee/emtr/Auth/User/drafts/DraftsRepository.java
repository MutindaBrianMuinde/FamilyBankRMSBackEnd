package co.ke.emtechhousee.emtr.Auth.User.drafts;

import aj.org.objectweb.asm.commons.Remapper;
import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DraftsRepository extends JpaRepository<DraftTable,Long> {
   Optional< DraftTable> findByEntityId(@NonNull Long entityId);
}
