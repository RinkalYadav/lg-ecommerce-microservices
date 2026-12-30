package com.lg.ecommerce.order.events;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component @Profile("dev")
public class LearningConsumer {
    private final EventProcessor processor;
    public LearningConsumer(EventProcessor processor){this.processor=processor;}
    @KafkaListener(id="s9-learning",topics="${events.topic.learning:lg160-producer-test}",groupId="${events.group.learning:lg161-learning-v1}",
            autoStartup="${events.learning.enabled:false}",concurrency="${events.consumer.concurrency:1}")
    public void read(ConsumerRecord<String,String> record){processor.learning(record);}
}
