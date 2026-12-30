package com.lg.ecommerce.inventory.events;

import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
@Configuration
public class OutboxSchedulerConfig {
    // Preserve the existing single-thread default for existing recovery jobs.
    @Bean("taskScheduler")
    public ThreadPoolTaskScheduler taskScheduler(){
        var scheduler=new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1); scheduler.setThreadNamePrefix("scheduling-");
        return scheduler;
    }

    @Bean("eventOutboxScheduler")
    public ThreadPoolTaskScheduler eventOutboxScheduler(){
        var scheduler=new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1); scheduler.setThreadNamePrefix("s9-outbox-");
        return scheduler;
    }
}
