package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRProductConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GFRProductConfigRepo extends JpaRepository<GFRProductConfig, Long> {
    Optional<GFRProductConfig> findByConfigName(String name);

    @Query(nativeQuery = true, value = """
            select gpc.id            as gpcId,
                   gpc.config_name   as configName,
                   gpc.created_at    as createdAt,
                   gpc.created_by    as createdBy,
                   gpc.updated_by    as updatedBy,
                   grc.mgt_type      as mgtType,
                   grc.recon_type    as reconType,
                   gfc.file_type     as fileType,
                   gfc.delimiter,
                   gfc.skip_lines    as skipLines,
                   gfc.sheet_index   as sheetIndex,
                   gfc.total_columns as totalColumns,
                   gfc.amount_format as amountFormat
            from gfr_products_config gpc
                     left join gfr_recontypes_config grc on gpc.id = grc.products_config_id
                     left join gfr_filetypes_config gfc on grc.id = gfc.recontype_id
            """)
    Page<GFRConfig> getAllGFRConfigs(Pageable pageable);

    boolean existsByConfigName(String configName);

    boolean existsByConfigNameAndIdNot(String configName, Long id);
}
