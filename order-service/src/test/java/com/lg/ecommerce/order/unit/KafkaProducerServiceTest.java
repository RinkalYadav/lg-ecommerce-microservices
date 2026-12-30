package com.lg.ecommerce.order.unit;

import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.kafka.KafkaProducerService;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class KafkaProducerServiceTest {

    @Mock
    private KafkaTemplate<String, String> template;

    private KafkaProducerService producer;

    private final ObjectMapper mapper =
            JsonMapper.builder().build();

    @BeforeEach
    void setup() {

        Clock clock = Clock.fixed(
                Instant.parse("2026-12-30T06:00:00Z"),
                ZoneOffset.UTC
        );

        producer = new KafkaProducerService(
                template,
                mapper,
                clock
        );
    }

    private SendResult<String, String> result(
            String key,
            String value) {

        var record = new ProducerRecord<>(
                KafkaProducerService.TOPIC,
                key,
                value
        );

        var metadata = new RecordMetadata(
                new TopicPartition(
                        KafkaProducerService.TOPIC,
                        1
                ),
                7L,
                0,
                0L,
                -1,
                -1
        );

        return new SendResult<>(record, metadata);
    }

    @Test
    void publishesStringWithoutKey() {

        var expected = result(null, "Hello Kafka");

        when(template.send(
                KafkaProducerService.TOPIC,
                null,
                "Hello Kafka"
        )).thenReturn(
                CompletableFuture.completedFuture(expected)
        );

        var actual = producer.publish("Hello Kafka").join();

        assertEquals(7L, actual.getRecordMetadata().offset());
        assertEquals(1, actual.getRecordMetadata().partition());

        verify(template).send(
                KafkaProducerService.TOPIC,
                null,
                "Hello Kafka"
        );
    }

    @Test
    void publishesCorrectTopicKeyAndValue() {

        var expected = result("order-101", "Test");

        when(template.send(
                KafkaProducerService.TOPIC,
                "order-101",
                "Test"
        )).thenReturn(
                CompletableFuture.completedFuture(expected)
        );

        var actual = producer
                .publish("order-101", "Test")
                .join();

        assertEquals(
                "order-101",
                actual.getProducerRecord().key()
        );

        assertEquals(
                "Test",
                actual.getProducerRecord().value()
        );

        verify(template).send(
                KafkaProducerService.TOPIC,
                "order-101",
                "Test"
        );
    }

    @Test
    void publishesStructuredJson() {

        when(template.send(
                eq(KafkaProducerService.TOPIC),
                eq("order-101"),
                anyString()
        )).thenAnswer(invocation -> {

            String json = invocation.getArgument(2);

            return CompletableFuture.completedFuture(
                    result("order-101", json)
            );
        });

        var actual = producer
                .publishJson("order-101", "JSON test")
                .join();

        var json = mapper.readTree(
                actual.getProducerRecord().value()
        );

        assertEquals(
                "PRODUCER_TEST",
                json.path("eventType").asText()
        );

        assertEquals(
                "JSON test",
                json.path("message").asText()
        );

        assertEquals(
                "2026-12-30T06:00:00Z",
                json.path("timestamp").asText()
        );

        assertDoesNotThrow(() ->
                java.util.UUID.fromString(
                        json.path("eventId").asText()
                )
        );
    }

    @Test
    void waitsForAsynchronousCompletion() {

        CompletableFuture<SendResult<String, String>>
                brokerFuture = new CompletableFuture<>();

        when(template.send(
                KafkaProducerService.TOPIC,
                "key",
                "message"
        )).thenReturn(brokerFuture);

        var returnedFuture =
                producer.publish("key", "message");

        assertFalse(returnedFuture.isDone());

        brokerFuture.complete(
                result("key", "message")
        );

        assertEquals(
                7L,
                returnedFuture.join()
                        .getRecordMetadata().offset()
        );
    }

    @Test
    void propagatesAsynchronousFailure() {

        when(template.send(
                KafkaProducerService.TOPIC,
                "key",
                "message"
        )).thenReturn(
                CompletableFuture.failedFuture(
                        new TimeoutException("Test timeout")
                )
        );

        var future =
                producer.publish("key", "message");

        var exception = assertThrows(
                CompletionException.class,
                future::join
        );

        assertInstanceOf(
                TimeoutException.class,
                exception.getCause()
        );
    }

    @Test
    void propagatesSynchronousFailure() {

        when(template.send(
                KafkaProducerService.TOPIC,
                "key",
                "message"
        )).thenThrow(
                new TimeoutException("Metadata timeout")
        );

        var future =
                producer.publish("key", "message");

        var exception = assertThrows(
                CompletionException.class,
                future::join
        );

        assertInstanceOf(
                TimeoutException.class,
                exception.getCause()
        );
    }

    @Test
    void rejectsInvalidMessagesAndKeys() {

        assertThrows(
                OrderException.class,
                () -> producer.publish("")
        );

        assertThrows(
                OrderException.class,
                () -> producer.publish((String) null)
        );

        assertThrows(
                OrderException.class,
                () -> producer.publish(" ".repeat(10))
        );

        assertThrows(
                OrderException.class,
                () -> producer.publish("x".repeat(1001))
        );

        assertThrows(
                OrderException.class,
                () -> producer.publish("", "message")
        );

        assertThrows(
                OrderException.class,
                () -> producer.publish(
                        "k".repeat(101),
                        "message"
                )
        );

        verifyNoInteractions(template);
    }
}