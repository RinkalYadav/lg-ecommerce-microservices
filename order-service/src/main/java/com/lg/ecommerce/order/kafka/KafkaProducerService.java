package com.lg.ecommerce.order.kafka;

import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.kafka.dto.KafkaTestEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
public class KafkaProducerService {

    public static final String TOPIC =
            "lg160-producer-test";

    private static final Logger log =
            LoggerFactory.getLogger(
                    KafkaProducerService.class
            );

    private final KafkaTemplate<String, String> kafkaTemplate;

    private final ObjectMapper objectMapper;

    private final Clock clock;

    public KafkaProducerService(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            Clock clock) {

        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    // Publish a string without a key
    public CompletableFuture<SendResult<String, String>>
    publish(String message) {

        return publish(null, message);
    }

    // Publish a string with an optional key
    public CompletableFuture<SendResult<String, String>>
    publish(String key, String message) {

        validate(key, message);

        return send(key, message);
    }

    // Publish a structured JSON event
    public CompletableFuture<SendResult<String, String>>
    publishJson(String key, String message) {

        validate(key, message);

        final String json;

        try {

            KafkaTestEvent event = new KafkaTestEvent(
                    UUID.randomUUID(),
                    "PRODUCER_TEST",
                    message,
                    Instant.now(clock).toString()
            );

            json = objectMapper.writeValueAsString(event);

        } catch (RuntimeException exception) {

            log.warn(
                    "Kafka JSON serialization failed: {}",
                    exception.getClass().getSimpleName()
            );

            return CompletableFuture.failedFuture(exception);
        }

        return send(key, json);
    }

    private CompletableFuture<SendResult<String, String>>
    send(String key, String value) {

        try {

            return kafkaTemplate
                    .send(TOPIC, key, value)
                    .whenComplete((result, exception) -> {

                        if (exception != null) {

                            log.warn(
                                    "Kafka publishing failed for topic {}: {}",
                                    TOPIC,
                                    exception.getClass().getSimpleName()
                            );

                        } else {

                            var metadata =
                                    result.getRecordMetadata();

                            log.info(
                                    "Kafka acknowledged: topic={}, partition={}, offset={}",
                                    metadata.topic(),
                                    metadata.partition(),
                                    metadata.offset()
                            );
                        }
                    });

        } catch (RuntimeException exception) {

            log.warn(
                    "Kafka send failed before returning a future: {}",
                    exception.getClass().getSimpleName()
            );

            return CompletableFuture.failedFuture(exception);
        }
    }

    private void validate(String key, String message) {

        if (message == null
                || message.isBlank()
                || message.length() > 1000) {

            throw OrderException.bad("Invalid message");
        }

        if (key != null
                && (key.isBlank() || key.length() > 100)) {

            throw OrderException.bad("Invalid message key");
        }
    }
}