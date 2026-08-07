package co.ke.emtechhousee.emtr.Utils.GLBalances.Service;


import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
public class BalancesConfig {

    @Bean(name = "glBalanceExecutor")
    public Executor glBalanceSaver() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("gl-balance-save-");
        executor.initialize();
        return executor;
    }
}
