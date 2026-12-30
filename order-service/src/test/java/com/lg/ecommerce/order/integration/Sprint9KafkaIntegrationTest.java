package com.lg.ecommerce.order.integration;

import com.lg.ecommerce.order.OrderServiceApplication;
import com.lg.ecommerce.order.events.*;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes={OrderServiceApplication.class,OrderTestSupport.TimeConfig.class},properties={
        "spring.cloud.config.enabled=false","spring.cloud.config.import-check.enabled=false","spring.config.import=",
        "events.consumer.enabled=true","events.learning.enabled=true","events.consumer.retry-backoff-ms=50"})
@ActiveProfiles({"test","dev"}) @DirtiesContext
@EmbeddedKafka(partitions=3,topics={"lg.orders.v1","lg.payments.v1","lg.inventory.v1","lg.notifications.v1",
    "lg160-producer-test","lg.orders.v1.DLT","lg.payments.v1.DLT","lg.inventory.v1.DLT","lg.notifications.v1.DLT","lg160-producer-test.DLT"},
    bootstrapServersProperty="spring.kafka.bootstrap-servers",brokerProperties={"auto.create.topics.enable=false"})
class Sprint9KafkaIntegrationTest extends OrderTestSupport {
    @Autowired OutboxRepository rows;
    @Autowired OutboxSender sender;
    @Autowired ProcessedEventRepository receipts;
    @Autowired KafkaTemplate<String,String> kafka;
    @Autowired EmbeddedKafkaBroker broker;
    @Autowired KafkaListenerEndpointRegistry listeners;

    @DynamicPropertySource static void db(DynamicPropertyRegistry registry){h2(registry,"s9_kafka");}

    @Test void checkoutOutboxNotificationAndReplay()throws Exception{
        NOW.set(NOW.get().truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        var reply=checkout("s9-checkout");assertEquals(201,reply.status());String number=number(reply);
        assertEquals(reply,checkout("s9-checkout"));
        var created=rows.findAll().stream().filter(x->number.equals(x.aggregateId)&&"OrderCreated".equals(x.eventType)).toList();
        assertEquals(1,created.size());var event=created.get(0);assertEquals("PENDING",event.status);
        sender.publish(event.id);
        assertEquals("PUBLISHED",rows.findById(event.id).orElseThrow().status);
        await(()->receipts.existsById("notification-router:"+event.eventId));
        var notification=rows.findAll().stream().filter(x->number.equals(x.aggregateId)&&"NotificationRequested".equals(x.eventType)).findFirst().orElseThrow();
        sender.publish(notification.id);
        await(()->receipts.existsById("notification-delivery:"+notification.eventId));
        assertEquals("DELIVERED_LOCAL",receipts.findById("notification-delivery:"+notification.eventId).orElseThrow().outcome);
        var duplicate=kafka.send(event.topic,event.messageKey,event.payload).get(10,TimeUnit.SECONDS).getRecordMetadata();
        var duplicateNotification=kafka.send(notification.topic,notification.messageKey,notification.payload).get(10,TimeUnit.SECONDS).getRecordMetadata();
        awaitOffset("lg-notification-router-v1",new TopicPartition(duplicate.topic(),duplicate.partition()),duplicate.offset()+1);
        awaitOffset("lg-notification-delivery-v1",new TopicPartition(duplicateNotification.topic(),duplicateNotification.partition()),duplicateNotification.offset()+1);
        assertEquals(1,rows.findAll().stream().filter(x->number.equals(x.aggregateId)&&"NotificationRequested".equals(x.eventType)).count());
        assertEquals(2,held());assertEquals(0,CONFIRM_MUTATIONS.get());
    }

    @Test void paymentEventsAreAuditedWithoutChangingSettlement()throws Exception{
        String number=number(checkout("s9-pay"));
        var pay="PAY-"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        var success=new EventEnvelope(UUID.randomUUID().toString(),"PaymentSucceeded",1,pay,number,Instant.now().toString(),
          Map.of("orderNumber",number,"paymentNumber",pay,"customerId",customer.id(),"amount","200.00","currency","INR","outcome","CAPTURE_VERIFIED"));
        var failed=new EventEnvelope(UUID.randomUUID().toString(),"PaymentFailed",1,pay,number,Instant.now().toString(),
          Map.of("orderNumber",number,"paymentNumber",pay,"customerId",customer.id(),"amount","200.00","currency","INR","outcome","ATTEMPT_FAILED"));
        for(var e:List.of(success,failed,success))kafka.send("lg.payments.v1",number,JSON.writeValueAsString(e)).get(10,TimeUnit.SECONDS);
        await(()->receipts.existsById("payment-audit:"+success.eventId())&&receipts.existsById("payment-audit:"+failed.eventId()));
        await(()->receipts.existsById("notification-router:"+success.eventId())&&receipts.existsById("notification-router:"+failed.eventId()));
        assertEquals("AWAITING_REST_SETTLEMENT",receipts.findById("payment-audit:"+success.eventId()).orElseThrow().outcome);
        assertEquals("FAILED_ATTEMPT_OBSERVED",receipts.findById("payment-audit:"+failed.eventId()).orElseThrow().outcome);
        assertEquals(com.lg.ecommerce.order.enums.OrderStatus.PENDING_PAYMENT,state(number));
        assertEquals(0,CONFIRM_MUTATIONS.get());
    }

    @Test void stockFactDoesNotMutateReservations()throws Exception{
        String eventId=UUID.randomUUID().toString();
        var event=new EventEnvelope(eventId,"InventoryChanged",1,"101","101",Instant.now().toString(),
          Map.of("productId",101,"movementType","STOCK_ADDED","quantity",2,"previousTotal",3,"previousReserved",0,"total",5,"reserved",0,"available",5));
        kafka.send("lg.inventory.v1","101",JSON.writeValueAsString(event)).get(10,TimeUnit.SECONDS);
        await(()->receipts.existsById("inventory-audit:"+eventId)&&receipts.existsById("notification-router:"+eventId));
        assertEquals(0,RESERVE_MUTATIONS.get());assertEquals(0,CONFIRM_MUTATIONS.get());
    }

    @Test void learningConsumerResumesAndCommitsOffsets()throws Exception{
        var container=listeners.getListenerContainer("s9-learning");assertNotNull(container);
        String id=UUID.randomUUID().toString();
        String payload=JSON.writeValueAsString(Map.of("eventId",id,"eventType","PRODUCER_TEST","message","restart-test","timestamp",Instant.now().toString()));
        container.stop();
        try{
            var sent=kafka.send("lg160-producer-test","learning",payload).get(10,TimeUnit.SECONDS).getRecordMetadata();
            assertFalse(receipts.existsById("learning:"+id));
            container.start();await(()->receipts.existsById("learning:"+id));
            awaitOffset("lg161-learning-v1",new TopicPartition(sent.topic(),sent.partition()),sent.offset()+1);
        }finally{if(!container.isRunning())container.start();}
    }

    @Test void malformedGoesToDeadLetterAndCommitsOnlyAfterRecovery()throws Exception{
        String malformed="{broken-"+UUID.randomUUID();
        var sent=kafka.send("lg160-producer-test","bad",malformed).get(10,TimeUnit.SECONDS).getRecordMetadata();
        var partition=new TopicPartition("lg160-producer-test.DLT",sent.partition());
        try(var consumer=new KafkaConsumer<String,String>(
            Map.of("bootstrap.servers",broker.getBrokersAsString(),"group.id","dlt-check-"+UUID.randomUUID(),"enable.auto.commit",false),
            new StringDeserializer(),new StringDeserializer())){
            consumer.assign(List.of(partition));consumer.seekToBeginning(List.of(partition));
            long end=System.nanoTime()+Duration.ofSeconds(20).toNanos();boolean found=false;
            while(!found&&System.nanoTime()<end){
                for(var record:consumer.poll(Duration.ofMillis(200))){
                    if(malformed.equals(record.value())){
                        assertEquals("bad",record.key());assertTrue(record.headers().iterator().hasNext());found=true;break;
                    }
                }
            }
            assertTrue(found,"DLT must contain original malformed payload");
        }
        awaitOffset("lg161-learning-v1",new TopicPartition(sent.topic(),sent.partition()),sent.offset()+1);
    }

    private void awaitOffset(String group,TopicPartition partition,long expected)throws Exception{
        try(var admin=Admin.create(Map.of("bootstrap.servers",broker.getBrokersAsString()))){
            await(()->{
                try{var offset=admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get(2,TimeUnit.SECONDS).get(partition);
                    return offset!=null&&offset.offset()>=expected;}
                catch(Exception ex){return false;}
            });
        }
    }
    private static void await(BooleanSupplier condition)throws InterruptedException{
        long end=System.nanoTime()+Duration.ofSeconds(30).toNanos();
        while(System.nanoTime()<end){if(condition.getAsBoolean())return;Thread.sleep(100);}
        assertTrue(condition.getAsBoolean(),"Timed out waiting for Kafka processing");
    }
}
