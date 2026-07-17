package co.ke.emtechhousee.emtr.ReconEngine.queue.events;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.queue.JobRepository;
import co.ke.emtechhousee.emtr.ReconEngine.queue.JobStatus;
import co.ke.emtechhousee.emtr.ReconEngine.queue.ReconciliationJob;
import co.ke.emtechhousee.emtr.ReconEngine.queue.configs.ReconConfig;
import co.ke.emtechhousee.emtr.ReconEngine.services.RangeHandler;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.exceptions.custom.ReconBusyException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.dto.FileMissChoiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;


@Component
@RequiredArgsConstructor
@Slf4j
public class RequestConsumer {

    private final RangeHandler rangeHandler;
    private final JobRepository jobRepository;
    private final RabbitTemplate rabbitTemplate;

    @RabbitListener(queues = ReconConfig.REQUESTED_QUEUE)
    @Retryable(
            retryFor = ReconBusyException.class,
            maxAttempts = 4,
            backoff = @Backoff(delay = 2000, multiplier = 1.5, maxDelay = 4000)
    )
    public void handle(RequestedEvent event) {

        ReconciliationJob job = jobRepository.findById(event.jobId()).orElseThrow(() -> new IllegalStateException("Unknown job: " + event.jobId()));
        if (job.getStatus() == JobStatus.COMPLETED || job.getStatus() == JobStatus.FAILED
                || job.getStatus() == JobStatus.FILE_MISSING_ACTION_REQUIRED) {
            log.info("Job {} already in terminal state {}, skipping redelivered message", job.getId(), job.getStatus());
            return;
        }

        job.setStatus(JobStatus.PROCESSING);
        jobRepository.save(job);

        try {
            if (event.dates().size() == 1) {
                ResponseEntity<?> result = rangeHandler.executeDate(event.moduleTypeId(), event.dates().get(0), event.sessionId(), event.proceedOnFileMiss());
                completeJob(job, result);
            } else {
                ReconRequestDto rangeDto = new ReconRequestDto();
                rangeDto.setModuleTypeId(event.moduleTypeId());
                rangeDto.setSessionId(event.sessionId());
                rangeDto.setProceedOnFileMiss(event.proceedOnFileMiss());
                rangeDto.setStartDate(event.dates().getFirst());
                rangeDto.setEndDate(event.dates().getLast());
                ResponseEntity<?> result = rangeHandler.executeRange(rangeDto);
                completeJob(job, result);
            }
        } catch (ResourceNotFoundException lockBusy) {
            if (isLockContentionMessage(lockBusy.getMessage())) {
                job.setLockRetryAttempts(job.getLockRetryAttempts() + 1);

                if (job.getLockRetryAttempts() == 1) {
                    job.setStatus(JobStatus.WAITING_FOR_LOCK);
                    jobRepository.save(job);
                    publishOutcome(job, OutcomeType.WAITING_FOR_LOCK,
                            "Another reconciliation is currently running for this module. "
                                    + "Your request is queued and will start automatically once it finishes.", null);
                } else {
                    jobRepository.save(job);
                }
                throw new ReconBusyException(lockBusy.getMessage());
            }

            failJob(job, lockBusy);
            throw lockBusy;

        } catch (FileMissChoiceException fmce) {
            job.setStatus(JobStatus.FILE_MISSING_ACTION_REQUIRED);
            job.setResultMessage(fmce.getMessage());
            job.setCompletedAt(Instant.now());
            jobRepository.save(job);

            List<Map<String, String>> missing = fmce.getMissingFiles().stream()
                    .map(m -> Map.of("missingFile", m.fileName()))
                    .toList();

            rabbitTemplate.convertAndSend(ReconConfig.EXCHANGE, ReconConfig.OUTCOME_QUEUE,
                    new OutcomeEvent(job.getId(), job.getRequestedByUserId(),
                            OutcomeType.FILE_MISSING_ACTION_REQUIRED, fmce.getMessage(), missing));

        } catch (Exception e) {
            failJob(job, e);
            throw new AmqpRejectAndDontRequeueException(e);
        }

    }

    @Recover
    public void recoverFromLockExhaustion(ReconBusyException ex, RequestedEvent event) {
        ReconciliationJob job = jobRepository.findById(event.jobId()).orElse(null);
        if (job == null) return;

        log.error("Job {} exhausted lock-wait retries for moduleType={}: {}",
                job.getId(), event.moduleTypeId(), ex.getMessage());

        job.setStatus(JobStatus.FAILED);
        job.setResultMessage("Timed out waiting for another reconciliation on this module to finish. "
                + "Please try again shortly, or contact support if this persists.");
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);

        rabbitTemplate.convertAndSend(
                ReconConfig.EXCHANGE, ReconConfig.OUTCOME_QUEUE,
                new OutcomeEvent(job.getId(), job.getRequestedByUserId(), OutcomeType.FAILED, job.getResultMessage()));
    }

    private boolean isLockContentionMessage(String message) {
        return message != null && message.contains("A similar request is currently being processed");
    }

    private void failJob(ReconciliationJob job, Exception e) {
        log.error("Reconciliation job {} failed", job.getId(), e);
        job.setStatus(JobStatus.FAILED);
        job.setResultMessage(e.getMessage());
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);

        rabbitTemplate.convertAndSend(
                ReconConfig.EXCHANGE, ReconConfig.OUTCOME_QUEUE,
                new OutcomeEvent(job.getId(), job.getRequestedByUserId(),
                        OutcomeType.FAILED, e.getMessage()));
    }

    private void publishOutcome(ReconciliationJob job, OutcomeType type, String message, List<Map<String, String>> missingFiles) {
        rabbitTemplate.convertAndSend(
                ReconConfig.EXCHANGE,
                ReconConfig.OUTCOME_QUEUE,
                new OutcomeEvent(job.getId(), job.getRequestedByUserId(), type, message, missingFiles)
        );
    }

    private void completeJob(ReconciliationJob job, ResponseEntity<?> result) {
        job.setStatus(JobStatus.COMPLETED);
        job.setResultMessage(extractMessage(result));
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);

        rabbitTemplate.convertAndSend(
                ReconConfig.EXCHANGE, ReconConfig.OUTCOME_QUEUE,
                new OutcomeEvent(job.getId(), job.getRequestedByUserId(), OutcomeType.COMPLETED, job.getResultMessage()));
    }

    private String extractMessage(ResponseEntity<?> result) {
        if (result.getBody() instanceof EntityResponse<?> er) return er.getMessage();
        if (result.getBody() instanceof Map<?, ?> map && map.get("message") != null) return map.get("message").toString();
        return "Reconciliation completed";
    }
}
