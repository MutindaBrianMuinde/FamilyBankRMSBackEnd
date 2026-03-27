package co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class IMTReaderRunner implements CommandLineRunner {

    private final MoneyGramDailyActivityFileReader filesReader;
    private final MoneyGramDailySummaryFileReader summayFileReader;
    private final WesternUnionDailyActivityFileReader westernUnionFileReader;
    private final WesternUnionCommissionFileReader westernUnionCommissionFileReader;
    private final WesternUnionSummaryFileReader westernUnionSummaryFileReader;

    public IMTReaderRunner(MoneyGramDailyActivityFileReader filesReader, MoneyGramDailySummaryFileReader summayFileReader, WesternUnionDailyActivityFileReader westernUnionFileReader, WesternUnionCommissionFileReader westernUnionCommissionFileReader, WesternUnionSummaryFileReader westernUnionSummaryFileReader) {
        this.filesReader = filesReader;
        this.summayFileReader = summayFileReader;
        this.westernUnionFileReader = westernUnionFileReader;
        this.westernUnionCommissionFileReader = westernUnionCommissionFileReader;
        this.westernUnionSummaryFileReader = westernUnionSummaryFileReader;
    }

    @Override
    public void run(String... args) throws Exception {
//        filesReader.readMoneyGramActivityFiles(SourceType.DESTINATION, 6l, "2026-03-09");
//        summayFileReader.readMoneyGramDailySummaryFiles(SourceType.BRIDGE, 6l, "2026-03-09");
//        westernUnionFileReader.readWesternUnionActivityFiles(SourceType.SOURCE, 7l, "2026-03-10");
//        westernUnionCommissionFileReader.readWesternUnionCommissionFiles(SourceType.DESTINATION, 7l, "2026-03-10");
//        westernUnionSummaryFileReader.readWesternUnionSummaryFiles(SourceType.BRIDGE, 7l, "2026-03-10");
    }
}
