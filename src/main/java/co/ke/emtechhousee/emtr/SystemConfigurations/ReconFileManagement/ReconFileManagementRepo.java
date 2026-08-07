package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement;

import lombok.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface ReconFileManagementRepo extends JpaRepository<ReconFileManagement, Long> {
//    Optional<ReconFileManagement> findByFileNameAndFileDateAndFileLoaded(@NonNull String fileName, @NonNull Date fileDate,boolean fileLoaded);

    Optional<ReconFileManagement> findByFileNameAndFileLoaded(@NonNull String fileName, boolean fileLoaded);


    Optional<ReconFileManagement> findByFileNameAndFileDate(@NonNull String fileName, @NonNull Date fileDate);

    Optional<ReconFileManagement> findByFileName(@NonNull String fileName);

    //    List<ReconFileManagement> findAllByReconTypeAndAndFileDate(@NonNull String reconType, @NonNull Date fileDate);
    @Query(nativeQuery = true, value = "SELECT * FROM recon_file_management WHERE DATE(file_date)=:fileDate AND recon_type=:reconType  ORDER BY file_name DESC")
    List<ReconFileManagement> fetchByReconTypeAndAndFileDate(@NonNull String reconType, @NonNull String fileDate);

//    List<ReconFileManagement> findAllByFileDate(@NonNull Date fileDate);

    @Query(nativeQuery = true, value = "SELECT * FROM recon_file_management WHERE DATE(file_date)=:fileDate  ORDER BY file_name DESC")
    List<ReconFileManagement> fetchByFileDate(@NonNull String fileDate);

    @Query(nativeQuery = true, value = "SELECT * FROM recon_file_management WHERE recon_type=:reconType  ORDER BY file_date DESC LIMIT 1")
    ReconFileManagement getLastReconFileRecord(@NonNull String reconType);

}
