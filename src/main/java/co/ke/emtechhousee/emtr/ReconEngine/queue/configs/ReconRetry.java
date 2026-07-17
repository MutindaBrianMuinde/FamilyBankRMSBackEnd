package co.ke.emtechhousee.emtr.ReconEngine.queue.configs;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.RetryCallback;
import org.springframework.retry.RetryContext;
import org.springframework.retry.RetryListener;
import org.springframework.retry.annotation.EnableRetry;

@Configuration
@EnableRetry
public class ReconRetry {

    @Bean
    public RetryListener lockWait(RabbitTemplate rabbitTemplate) {
        return new RetryListener() {
            @Override
            public <T, E extends Throwable> boolean open(RetryContext context, RetryCallback<T, E> callback) {
                return true;
            }
            @Override
            public <T, E extends Throwable> void onError(RetryContext context, org.springframework.retry.RetryCallback<T, E> callback, Throwable throwable) {
                context.setAttribute("lastError", throwable);
            }
        };
    }
}
