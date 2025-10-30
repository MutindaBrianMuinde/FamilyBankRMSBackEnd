package co.ke.emtechhousee.emtr.SystemConfigurations.Storage;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigRepository;
import co.ke.emtechhousee.emtr.MailComponent.MailService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.io.FileUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.Objects;

/**
 * LogFileListeners - this class contains methods that listens to the log files and update the
 * admin when the files need to be deleted.
 */
@Component
@RequiredArgsConstructor
public class MaxFolderSizeListener {
    @Value("${spring.application.resources-directory}")
    private String resources;
    @Value(("${spring.application.journals.password}"))
    private String val;
    private final MailService mailService;
    private final RoleConfigRepository roleConfigRepository;

    /**
     * resourcesFolderMaxSizeAlerter - this function notifies all admins once any folder in the resources
     * reaches 20 GB and need to be offloaded.
     * It runs after every 24 hours and loops through all folders in the resources converting their size to GB
     * and checks if they are greater than 20 GB. If so, it fetches all admins and emails them.
     */
    @Scheduled(cron = "0 0 0 * * ?")
    private void resourcesFolderMaxSizeAlerter() {
        File file = new File(resources);
        if (file.exists() && file.isDirectory()) {
            for (File subdir : Objects.requireNonNull(file.listFiles())) {
                if (subdir.isDirectory()) {
                    double size = FileUtils.sizeOfDirectory(subdir) / 1000000000.0; // get size in GB

                    if (size > 20) {
                        roleConfigRepository.getAllAdmins().forEach(adminEmail -> {
                            try {
                                mailService.sendEmail(adminEmail,
                                        "The size of folder " + subdir.getAbsolutePath() + " in Reconmaster resources folder  is approaching maximum limit. Please offload some files. Its current size is: " + size + " GBs",
                                        "Folder approaching maximum limit\n"
                                );
                            } catch (Exception e) {
                                System.out.println(e.getMessage());
                            }

                        });
                    }
                }
            }
        }else{
            System.out.println("Could not read the folder");
        }
    }
}
