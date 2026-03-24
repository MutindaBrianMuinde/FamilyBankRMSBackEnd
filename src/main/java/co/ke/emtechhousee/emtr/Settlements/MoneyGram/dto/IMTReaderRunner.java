package co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTDailyActivityFilesReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTDailySummayFileReader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class IMTReaderRunner implements CommandLineRunner {

    private final IMTDailyActivityFilesReader filesReader;
    private final IMTDailySummayFileReader summayFileReader;

    public IMTReaderRunner(IMTDailyActivityFilesReader filesReader, IMTDailySummayFileReader summayFileReader) {
        this.filesReader = filesReader;
        this.summayFileReader = summayFileReader;
    }

    @Override
    public void run(String... args) throws Exception {
//        filesReader.readMoneyGramActivityFiles(SourceType.DESTINATION, 6l, "2026-03-09");
        summayFileReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, 6l, "2026-03-09");
    }
}
