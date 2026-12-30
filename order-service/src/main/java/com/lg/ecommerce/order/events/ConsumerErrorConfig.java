package com.lg.ecommerce.order.events;

import java.time.Duration;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.*;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class ConsumerErrorConfig {
    @Bean
    public CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String,String> template,MeterRegistry metrics,
           @Value("${events.consumer.retry-attempts:2}")long retries,
           @Value("${events.consumer.retry-backoff-ms:1000}")long backoff) {
        if(retries<0||retries>10||backoff<0||backoff>30000)throw new IllegalArgumentException("Invalid Kafka retry configuration");
        var recoverer=new DeadLetterPublishingRecoverer(template,(record,ex)->new TopicPartition(record.topic()+".DLT",record.partition()));
        recoverer.setFailIfSendResultIsError(true);
        recoverer.setWaitForSendResultTimeout(Duration.ofSeconds(25));
        var handler=new DefaultErrorHandler((record,ex)->{
            recoverer.accept(record,ex);
            // If DLT send failed this line is never reached, and source offset isn't recovered.
            metrics.counter("s9.consumer.deadletter").increment();
        },new FixedBackOff(backoff,retries));
        handler.addNotRetryableExceptions(InvalidEventException.class);
        handler.setAckAfterHandle(true);
        handler.setRetryListeners((record,ex,attempt)->metrics.counter("s9.consumer.retry.attempt").increment());
        return handler;
    }
}
