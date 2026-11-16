package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRProductConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GFRProductConfigRepo extends JpaRepository<GFRProductConfig, Long> {

    @Query(nativeQuery = true, value = """
            select gpc.id                                   as gpcId,
                   gpc.created_at                           as createdAt,
                   gpc.created_by                           as createdBy,
                   gpc.updated_by                           as updatedBy,
                   grc.mgt_type                             as mgtType,
                   fc.file_type                             as fileType,
                   gfc.delimiter,
                   gfc.skip_lines                           as skipLines,
                   gfc.sheet_index                          as sheetIndex,
                   gfc.total_columns                        as totalColumns,
                   gfc.amount_format                        as amountFormat,
                   CONCAT(gm.gl_name, ' (', gm.gl_number, ')') as glConfig,
                   fc.file_name                             as fileName,
                   fc.file_extension                        as fileExtension,
                   fc.source_type                           as sourceType
            from gfr_products_config gpc
                     left join gfr_recontypes_config grc on gpc.id = grc.products_config_id
                     left join gfr_filetypes_config gfc on grc.id = gfc.recontype_id
                     left join file_config fc on fc.id = gpc.file_config_id
                     join gl_maintenance gm on gpc.gl_maintenance_id = gm.id
            where (cast(:searchTerm as text) is null
                   or lower(fc.file_name) like lower(concat('%', :searchTerm, '%'))
                   or lower(gm.gl_name) like lower(concat('%', :searchTerm, '%')))
            """)
    Page<GFRConfig> getAllGFRConfigs(@Param("searchTerm") String searchTerm, Pageable pageable);

    boolean existsByGlMaintenanceIdAndFileConfigId(Long glMaintenanceId, Long fileConfigId);

    Optional<GFRProductConfig> findByGlMaintenanceIdAndFileConfigId(@Param("glMaintenanceId") Long glMaintenanceId, Long configId);
}
