package com.lg.ecommerce.order.integration;

import com.lg.ecommerce.order.kafka.KafkaProducerService;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
@EmbeddedKafka(
        partitions = 3,
        topics = KafkaProducerService.TOPIC,
        bootstrapServersProperty = "spring.kafka.bootstrap-servers",
        brokerProperties = {
                "auto.create.topics.enable=false"
        }
)
class KafkaProducerIntegrationTest {

    @Autowired
    private KafkaProducerService producer;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private ObjectMapper mapper;

    @Test
    void publishesAndReadsStringMessage() throws Exception {

        String key = "order-" + UUID.randomUUID();

        var result = producer
                .publish(key, "Embedded Kafka test")
                .get(30, TimeUnit.SECONDS);

        var record = readAcknowledgedRecord(result);

        assertEquals(key, record.key());
        assertEquals("Embedded Kafka test", record.value());

        assertEquals(
                result.getRecordMetadata().partition(),
                record.partition()
        );

        assertEquals(
                result.getRecordMetadata().offset(),
                record.offset()
        );
    }

    @Test
    void publishesAndReadsJsonMessage() throws Exception {

        String key = "json-" + UUID.randomUUID();

        var result = producer
                .publishJson(key, "JSON integration test")
                .get(30, TimeUnit.SECONDS);

        var record = readAcknowledgedRecord(result);

        var json = mapper.readTree(record.value());

        assertEquals(key, record.key());

        assertEquals(
                "PRODUCER_TEST",
                json.path("eventType").asText()
        );

        assertEquals(
                "JSON integration test",
                json.path("message").asText()
        );

        assertDoesNotThrow(() ->
                UUID.fromString(
                        json.path("eventId").asText()
                )
        );

        assertDoesNotThrow(() ->
                java.time.Instant.parse(
                        json.path("timestamp").asText()
                )
        );
    }

    @Test
    void sameKeyUsesSamePartition() throws Exception {

        String key = "same-" + UUID.randomUUID();

        var first = producer.publish(key, "first")
                .get(30, TimeUnit.SECONDS);

        var second = producer.publish(key, "second")
                .get(30, TimeUnit.SECONDS);

        assertEquals(
                first.getRecordMetadata().partition(),
                second.getRecordMetadata().partition()
        );

        assertTrue(
                second.getRecordMetadata().offset()
                        > first.getRecordMetadata().offset()
        );
    }

    private ConsumerRecord<String, String>
    readAcknowledgedRecord(
            SendResult<String, String> result) {

        var metadata = result.getRecordMetadata();

        Map<String, Object> properties = Map.of(
                "bootstrap.servers",
                broker.getBrokersAsString(),

                "group.id",
                "lg160-test-" + UUID.randomUUID(),

                "enable.auto.commit",
                false
        );

        try (var consumer = new KafkaConsumer<>(
                properties,
                new StringDeserializer(),
                new StringDeserializer()
        )) {

            var partition = new TopicPartition(
                    metadata.topic(),
                    metadata.partition()
            );

            consumer.assign(List.of(partition));

            consumer.seek(
                    partition,
                    metadata.offset()
            );

            long deadline = System.nanoTime()
                    + Duration.ofSeconds(10).toNanos();

            while (System.nanoTime() < deadline) {

                for (var record :
                        consumer.poll(Duration.ofMillis(500))) {

                    if (record.offset() == metadata.offset()) {

                        return record;
                    }
                }
            }

            throw new AssertionError(
                    "Acknowledged Kafka record not found"
            );
        }
    }
}