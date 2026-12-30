package com.lg.ecommerce.order.events;

import java.util.Set;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
@Component
public class BusinessEventListeners {
    private final EventProcessor processor;private final MeterRegistry metrics;
    private final String orders,payments,inventory;
    public BusinessEventListeners(EventProcessor processor,MeterRegistry metrics,
           @Value("${events.topic.orders:lg.orders.v1}")String orders,
           @Value("${events.topic.payments:lg.payments.v1}")String payments,
           @Value("${events.topic.inventory:lg.inventory.v1}")String inventory){
        this.processor=processor;this.metrics=metrics;this.orders=orders;this.payments=payments;this.inventory=inventory;
    }
    @KafkaListener(id="s9-payment-audit",topics="${events.topic.payments:lg.payments.v1}",groupId="${events.group.payment:lg-order-payment-audit-v1}",
           autoStartup="${events.consumer.enabled:false}",concurrency="${events.consumer.concurrency:1}")
    public void payment(ConsumerRecord<String,String> record){timed("payment-audit",()->processor.payment(record));}

    @KafkaListener(id="s9-inventory-audit",topics="${events.topic.inventory:lg.inventory.v1}",groupId="${events.group.inventory:lg-order-inventory-audit-v1}",
           autoStartup="${events.consumer.enabled:false}",concurrency="${events.consumer.concurrency:1}")
    public void inventory(ConsumerRecord<String,String> record){timed("inventory-audit",()->processor.inventory(record));}

    @KafkaListener(id="s9-notification-router",topics={"${events.topic.orders:lg.orders.v1}","${events.topic.payments:lg.payments.v1}","${events.topic.inventory:lg.inventory.v1}"},
           groupId="${events.group.notification-router:lg-notification-router-v1}",autoStartup="${events.consumer.enabled:false}",concurrency="${events.consumer.concurrency:1}")
    public void route(ConsumerRecord<String,String> record){
        timed("notification-router",()->{
            Set<String> types;
            if(orders.equals(record.topic()))types=EventDecoder.ORDER;
            else if(payments.equals(record.topic()))types=EventDecoder.PAYMENT;
            else if(inventory.equals(record.topic()))types=Set.of("InventoryChanged");
            else throw EventDecoder.bad();
            processor.routeNotification(record,types);
        });
    }

    @KafkaListener(id="s9-notification-delivery",topics="${events.topic.notifications:lg.notifications.v1}",
           groupId="${events.group.notification-delivery:lg-notification-delivery-v1}",autoStartup="${events.consumer.enabled:false}",concurrency="${events.consumer.concurrency:1}")
    public void deliver(ConsumerRecord<String,String> record){timed("notification-delivery",()->processor.deliverNotification(record));}

    private void timed(String consumer,Runnable work){
        long start=System.nanoTime();
        try{work.run();}
        catch(RuntimeException e){metrics.counter("s9.consumer.failure","consumer",consumer).increment();throw e;}
        finally{metrics.timer("s9.consumer.duration","consumer",consumer).record(System.nanoTime()-start,java.util.concurrent.TimeUnit.NANOSECONDS);}
    }
}
