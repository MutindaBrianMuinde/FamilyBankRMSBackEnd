package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.Utils.mailutil.records.MailConfigRequestDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Service
public interface MailService {
//    void createConfiguration(MailConfigRequestDTO mailConfigRequestDTO);
//
//    void updateConfiguration(MailConfigRequestDTO mailConfigRequestDTO);
//
//    MailConfigRequestDTO getConfigurationById(Long id);
//
//    Page<MailConfigRequestDTO> getConfigurations(Pageable pageable);
//    MailConfigRequestDTO getConfigurationsSet();

    void resetCredential();

    String getAuthorizationUrl();

    void handleAuthorizationCode(String code) throws Exception;


    void readInboxAndDownloadAttachmentsGmail(int sheduledTimeInterval) throws Exception;

    void readInboxAndDownloadAttachments(int scheduledTime ) throws Exception;

    void uploadSecretFile(MultipartFile file) throws IOException;
}
