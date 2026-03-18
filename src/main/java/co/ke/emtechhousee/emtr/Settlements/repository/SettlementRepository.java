package co.ke.emtechhousee.emtr.Settlements.repository;


import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.*;


@Repository
public interface SettlementRepository extends JpaRepository<Settlements, Long> {

}