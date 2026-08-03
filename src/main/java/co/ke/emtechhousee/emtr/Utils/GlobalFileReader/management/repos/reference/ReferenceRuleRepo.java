package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.reference;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ReferenceRuleRepo extends JpaRepository<ReferenceRule, Long> {
}
