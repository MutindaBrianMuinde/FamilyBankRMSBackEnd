package co.ke.emtechhousee.emtr.ReconEngine.queue;


import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.queue.configs.ReconConfig;
import co.ke.emtechhousee.emtr.ReconEngine.queue.events.RequestedEvent;
import co.ke.emtechhousee.emtr.ReconEngine.services.RangeHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class Dispatcher {

    private final JobRepository jobRepository;
    private final RabbitTemplate rabbitTemplate;
    private final RangeHandler rangeHandler;

    public String dispatch(ReconRequestDto reconRequest, String userId) {
        List<String> dates = (reconRequest.getReconDate() != null && !reconRequest.getReconDate().isBlank())
                ? List.of(reconRequest.getReconDate())
                : rangeHandler.stageDates(reconRequest.getStartDate(), reconRequest.getEndDate());

        ReconciliationJob job = new ReconciliationJob();
        job.setModuleTypeId(reconRequest.getModuleTypeId());
        job.setSessionId(reconRequest.getSessionId());
        job.setProceedOnFileMiss(Boolean.TRUE.equals(reconRequest.getProceedOnFileMiss()));
        job.setDates(dates);
        job.setRequestedByUserId(userId);
        job.setStatus(JobStatus.QUEUED);
        job.setLockRetryAttempts(0);
        job.setRequestedAt(Instant.now());
        job = jobRepository.save(job);


        rabbitTemplate.convertAndSend(
                ReconConfig.EXCHANGE,
                ReconConfig.REQUESTED_QUEUE,
                new RequestedEvent(job.getId(),job.getModuleTypeId(), job.getSessionId(), job.isProceedOnFileMiss(), job.getDates()));

        return job.getId();

    }
}
