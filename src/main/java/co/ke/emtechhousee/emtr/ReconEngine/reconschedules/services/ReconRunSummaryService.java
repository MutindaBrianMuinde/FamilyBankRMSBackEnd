package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OutstandingTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Date;

@Service
@RequiredArgsConstructor
public class ReconRunSummaryService {

    private final OutstandingTrackerRepository trackerRepository;
    private final TransactionsRepository transactionsRepository;
    private final ReconHelperMethods helperMethods;

    public record ReconRunSummary(long newOutstandings, long resolvedToday) {}

    @Transactional(readOnly = true)
    public ReconRunSummary summarise(Long moduleTypeId, Long sessionId, LocalDate date) {
        Date reconDate = toDate(date);
        long newOut = trackerRepository.countNewOutstandings(moduleTypeId, reconDate);
        long resolved = (sessionId != null)
                ? transactionsRepository.countResolvedTodayBySession(moduleTypeId, reconDate, CONSTANTS.MATCH, sessionId)
                : transactionsRepository.countResolvedToday(moduleTypeId, reconDate, CONSTANTS.MATCH);
        return new ReconRunSummary(newOut, resolved);
    }

    private Date toDate(LocalDate date) {
        try {
            return helperMethods.parseReconDate(date.toString());
        } catch (Exception e) {
            throw new IllegalStateException("Cannot parse recon date " + date, e);
        }
    }
}