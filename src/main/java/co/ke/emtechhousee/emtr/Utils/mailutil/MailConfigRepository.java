package co.ke.emtechhousee.emtr.Utils.mailutil;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MailConfigRepository extends JpaRepository<MailConfigEntity, Long> {
}
