package co.ke.emtechhousee.emtr;

import co.ke.emtechhousee.emtr.ATMRecon.Data.MatchResult;
import co.ke.emtechhousee.emtr.ATMRecon.JounalProcessing.JournalConverter;
import co.ke.emtechhousee.emtr.ATMRecon.JounalProcessing.JournalDownload;
import co.ke.emtechhousee.emtr.ATMRecon.ProcessedAtmData;
import co.ke.emtechhousee.emtr.ATMRecon.Processes.MatchEngine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Slf4j
class EmtReconMasterApplicationTests {
    @Autowired
    private JournalConverter journalConverter;
    @Autowired
    private JournalDownload journalDownload;
    @Autowired
    private MatchEngine matchEngine;

//	@Test
	public void testAtm() throws IOException {
        List<String> lines = Files.readAllLines(Path.of("/home/fredrick" +
                "/Documents/projects/EMTech/EMT_Reconciliation_Auto/src/main/resources/stringtoolong.txt"));

        Map<String, String> jData = new HashMap<>();
        jData.put("test",String.join("\n", lines));
        var dt = journalConverter.processJFileData(jData, "20230727");
        Map<String, ProcessedAtmData> pmap = new HashMap<>();
        MatchResult result = matchEngine.matchRecordsOVsT(dt.getRecordsWithRRN(),
                pmap);
        var journals = result.getUnmatchedJournals();
        assertThat(journals).isNotNull();
        assertThat(journals).hasSize(1);
        assertThat(journals.get(0).getAtmBranch().trim()).isEqualTo("KILIMANI" +
                " BRANCH ATM 1");

        dt = journalConverter.processJFileData(jData, "20230727");
        dt.getRecordsWithRRN().get("320812799144").setCardacceptorterminalidentity("EBBC");
        result = matchEngine.matchRecordsOVsT(dt.getRecordsWithRRN(),
                pmap);
        journals = result.getUnmatchedJournals();
        assertThat(journals.get(0).getAtmBranch().trim()).isEqualTo("KILIMANI ATM1");
    }

//    @Test
//    public cleavoid testJournalConversion() throws IOException{
//        Map<String, String> journals = journalDownload.fileReader(new Date(1684936614000L));
//        assertThat(journals).hasSizeGreaterThan(40);
//        AtmRecord data = journalConverter.processJFileData(journals, "20230524");
//        assertThat(data.getRecordsWithRRN()).isNotEmpty();
//
//        var matched = matchEngine.matchRecordsOVsT(data.getRecordsWithRRN(), new HashMap<>());
//
//        List<ProcessedAtmData> remainingAtms = matchEngine.filterOutInvalidJData(matched.getUnmatchedJournals());
//        assertThat(remainingAtms).hasSizeGreaterThan(100000);
//        remainingAtms.forEach((rec)->{
//            assertThat(rec.getLocaltransactiontime()).isNotNull();
//            assertThat(rec.getCardacceptorterminalidentity()).isNotNull();
//        });
//    }

}
