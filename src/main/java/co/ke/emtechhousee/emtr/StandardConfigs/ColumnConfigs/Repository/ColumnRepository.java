package co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Repository;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.Models.Column;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ColumnRepository extends JpaRepository<Column, Long> {

    Optional<Column> findByColumnName(String columnName);

    boolean existsByColumnName(String columnName);

    @Query(value = "SELECT c.headerName FROM Column c")
    List<String> findAllHeaderNames();
}