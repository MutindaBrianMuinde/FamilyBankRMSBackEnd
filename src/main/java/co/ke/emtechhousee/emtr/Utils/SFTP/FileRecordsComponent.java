package co.ke.emtechhousee.emtr.Utils.SFTP;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;

@Component
@RequiredArgsConstructor
@Slf4j
public class FileRecordsComponent  {
    @Value("${recon-files-management.atm.file-date}")
    private String atmFileDate;
    @Value("${recon-files-management.equitel-airtime.file-date}")
    private String equitelFileDate;

    private final ReconFileManagementService reconFileManagementService;

    public void initATMReconFileManagement(String atmFileDate, String fileName){

        DateTimeFormatter inputFormatter = DateTimeFormatter.ofPattern("yyyyMMdd");

        LocalDate localDate = LocalDate.parse(atmFileDate, inputFormatter);

        String atmFile = fileName + "."+atmFileDate+".csv";

        Date date = java.sql.Date.valueOf(localDate);

        this.reconFileManagementService.keepFileRecord(atmFile, date, "ATM_RECON", "FINACLE", true);
    }

    public void initEquitelReconFileManagement(String equitelAirtimeFileDate, String fileName, String fileType) throws ParseException {

        SimpleDateFormat inputFormatter = new SimpleDateFormat("dd-MMM-yyyy");

        Date date = inputFormatter.parse(equitelAirtimeFileDate);

        String equitelFile = fileName + "."+equitelAirtimeFileDate+".csv";

        this.reconFileManagementService.keepFileRecord(equitelFile, date, "AIRTIME_RECON", fileType, true);
    }

    @Bean
    CommandLineRunner sftpRunner() {
        return args -> {
            log.info("-------------------------init ATM Files");
            initATMReconFileManagement(atmFileDate, "FFile");
            initATMReconFileManagement(atmFileDate, "FFile_TZ");
            initATMReconFileManagement(atmFileDate, "FFileDRC");
            initATMReconFileManagement(atmFileDate, "FFileRW");
            initATMReconFileManagement(atmFileDate, "FFileSS");
            initATMReconFileManagement(atmFileDate, "FFileUG");

            log.info("-------------------------init Equitel Airtime Files");
            initEquitelReconFileManagement(equitelFileDate, "FinserveAirtime", "FINSERVE");
            initEquitelReconFileManagement(equitelFileDate, "Fin_Finserve_Airtime", "FINACLE");

            System.out.println("Initialization is okay");
        };
    }


}
