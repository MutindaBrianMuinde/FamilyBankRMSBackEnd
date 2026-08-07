package co.ke.emtechhousee.emtr.SystemConfigurations.logging;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;


import java.io.File;
import java.io.FileOutputStream;
import java.util.Date;

@Slf4j
@Component
public class EventLog {
    @Value("${spring.application.files.logs.event-log}")
    private String eventLogFilePath;

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup(ApplicationReadyEvent ignored) {
        log.info("Application started successfully.");
        File eventFile = new File(eventLogFilePath);
        try {
            FileOutputStream fs = new FileOutputStream(eventFile, true);
            String text = "";
            text += new Date().toString();
            text += "   -- Application starting \n";
            fs.write(text.getBytes());
            fs.close();
        }catch (Exception ignored1){
        }
    }

    @PreDestroy
    public void shutdownApplication() {
        log.warn("Stopping application");
        File eventFile = new File(eventLogFilePath);
        try {
            FileOutputStream fs = new FileOutputStream(eventFile, true);
            String text = "";
            text += new Date().toString();
            text += "   -- Application stopping \n";
            fs.write(text.getBytes());
            fs.close();
        }catch (Exception ignored1){
        }
    }
}
