package com.example.chat.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import com.example.chat.constants.OutboxConstants;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
@EnableScheduling
public class OutboxConfig {
    @Bean(name = OutboxConstants.EXECUTOR_BEAN, destroyMethod = "shutdown")
    public ExecutorService notificationOutboxExecutor(
            @Value(OutboxConstants.WORKER_COUNT_PROPERTY) int workerCount
    ) {
        if (workerCount <= 0) {
            throw new IllegalArgumentException(OutboxConstants.INVALID_WORKER_COUNT);
        }
        return Executors.newFixedThreadPool(workerCount);
    }
}
