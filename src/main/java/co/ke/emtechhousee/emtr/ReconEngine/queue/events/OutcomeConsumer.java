package co.ke.emtechhousee.emtr.ReconEngine.queue.events;

import co.ke.emtechhousee.emtr.ReconEngine.queue.configs.ReconConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutcomeConsumer {

    private final SimpMessagingTemplate messagingTemplate;

    @RabbitListener(queues = ReconConfig.OUTCOME_QUEUE)
    public void handle(OutcomeEvent event) {
        messagingTemplate.convertAndSendToUser(
                event.userId(),
                "/queue/reconciliation-status",
                event
        );
    }
}
