package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRFileReconType;
import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReconMgtRepo extends JpaRepository<ReconMgt, Long> {
    @Query(nativeQuery = true, value = "SELECT * FROM recon_mgt WHERE type = :type ORDER BY id DESC")
    List<ReconMgt> findAllByType(@NonNull String type);

    @Query(nativeQuery = true, value = "select file_type as fileType, recon_type as reconType from recon_file_config")
    List<GFRFileReconType> getFileTypeAndReconTypes();

    @Modifying
    @Query("DELETE FROM ReconMgt r WHERE r.glNumber = :glNumber AND DATE(r.reconDate) >= DATE(:reconDate)")
    void deleteByGlNumberAndReconDate(String glNumber, java.util.Date reconDate);
}
