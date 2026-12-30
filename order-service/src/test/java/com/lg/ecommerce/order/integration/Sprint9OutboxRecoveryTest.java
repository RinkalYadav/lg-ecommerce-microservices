package com.lg.ecommerce.order.integration;

import com.lg.ecommerce.order.OrderServiceApplication;
import com.lg.ecommerce.order.events.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(classes={OrderServiceApplication.class,OrderTestSupport.TimeConfig.class},properties={
    "spring.cloud.config.enabled=false","spring.cloud.config.import-check.enabled=false","spring.config.import=","events.outbox.max-attempts=2"})
@ActiveProfiles("test")
class Sprint9OutboxRecoveryTest extends OrderTestSupport {
    @Autowired OutboxWriter writer;
    @Autowired OutboxRepository rows;
    @Autowired OutboxSender sender;
    @Autowired TransactionTemplate transactions;
    @MockitoBean KafkaTemplate<String,String> kafka;
    @DynamicPropertySource static void db(DynamicPropertyRegistry registry){h2(registry,"s9_outbox_recovery");}

    @Test void failuresParkAndBlockSuccessorsUntilManualRequeue(){
        UUID first=UUID.randomUUID(),second=UUID.randomUUID();
        String aggregate=UUID.randomUUID().toString();
        transactions.executeWithoutResult(tx->{
            writer.append(first,"lg.orders.v1","OrderCreated",aggregate,aggregate,aggregate,Map.of("test",true));
            writer.append(second,"lg.orders.v1","OrderConfirmed",aggregate,aggregate,aggregate,Map.of("test",true));
        });
        long a=row(first).id,b=row(second).id;
        when(kafka.send(anyString(),anyString(),anyString())).thenReturn(CompletableFuture.failedFuture(new TimeoutException("test")));
        sender.publish(a);assertEquals(1,row(first).attempts);
        sender.publish(b);verify(kafka,times(1)).send(anyString(),anyString(),anyString());
        advance(5);sender.publish(a);assertEquals("PARKED",row(first).status);
        sender.publish(b);verify(kafka,times(2)).send(anyString(),anyString(),anyString());
        // Test-only equivalent of operator requeue; original ID/payload are unchanged.
        transactions.executeWithoutResult(tx->{var e=rows.lock(a).orElseThrow();e.status="PENDING";e.attempts=0;e.nextAttemptAt=Instant.EPOCH;});
        when(kafka.send(anyString(),anyString(),anyString())).thenAnswer(invocation->{
            var record=new ProducerRecord<String,String>(invocation.getArgument(0),invocation.getArgument(1),invocation.getArgument(2));
            return CompletableFuture.completedFuture(new SendResult<>(record,new RecordMetadata(new TopicPartition(record.topic(),0),0L,0,0L,-1,-1)));
        });
        sender.publish(a);sender.publish(b);
        assertEquals("PUBLISHED",row(first).status);assertEquals("PUBLISHED",row(second).status);
        assertEquals(first.toString(),row(first).eventId);
    }
    private OutboxEvent row(UUID id){return rows.findAll().stream().filter(e->e.eventId.equals(id.toString())).findFirst().orElseThrow();}
}
