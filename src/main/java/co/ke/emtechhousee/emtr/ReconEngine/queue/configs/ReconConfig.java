package co.ke.emtechhousee.emtr.ReconEngine.queue.configs;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ReconConfig {
    public static final String EXCHANGE = "reconciliation.exchange";
    public static final String REQUESTED_QUEUE = "reconciliation.requested";
    public static final String OUTCOME_QUEUE = "reconciliation.outcome";
    public static final String DLX = "reconciliation.dlx";
    public static final String REQUESTED_DLQ = "reconciliation.requested.dlq";

    @Bean public TopicExchange reconciliationExchange() { return new TopicExchange(EXCHANGE); }
    @Bean public DirectExchange deadLetterExchange() { return new DirectExchange(DLX); }

    @Bean
    public Queue requestedQueue() {
        return QueueBuilder.durable(REQUESTED_QUEUE)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", REQUESTED_DLQ)
                .build();
    }

    @Bean public Queue requestedDlq() { return QueueBuilder.durable(REQUESTED_DLQ).build(); }
    @Bean public Queue outcomeQueue() { return QueueBuilder.durable(OUTCOME_QUEUE).build(); }

    @Bean
    public Binding requestedBinding() {
        return BindingBuilder.bind(requestedQueue()).to(reconciliationExchange()).with(REQUESTED_QUEUE);
    }

    @Bean
    public Binding dlqBinding() {
        return BindingBuilder.bind(requestedDlq()).to(deadLetterExchange()).with(REQUESTED_DLQ);
    }

    @Bean
    public Binding outcomeBinding() {
        return BindingBuilder.bind(outcomeQueue()).to(reconciliationExchange()).with(OUTCOME_QUEUE);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

}
