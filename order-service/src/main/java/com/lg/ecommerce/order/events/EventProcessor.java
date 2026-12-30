package com.lg.ecommerce.order.events;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import jakarta.persistence.EntityManager;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import com.lg.ecommerce.order.orchestration.OrderTransactions;
import com.lg.ecommerce.order.exception.OrderException;
import tools.jackson.databind.ObjectMapper;

@Service
public class EventProcessor {
    private final EntityManager em; private final ProcessedEventRepository receipts;
    private final OrderTransactions orders; private final OutboxWriter outbox;
    private final EventDecoder decoder; private final ObjectMapper json; private final Clock clock;
    private final MeterRegistry metrics; private final String notificationTopic;
    public EventProcessor(EntityManager em,ProcessedEventRepository receipts,OrderTransactions orders,
          OutboxWriter outbox,EventDecoder decoder,ObjectMapper json,Clock clock,MeterRegistry metrics,
          @Value("${events.topic.notifications:lg.notifications.v1}") String notificationTopic){
        this.em=em;this.receipts=receipts;this.orders=orders;this.outbox=outbox;
        this.decoder=decoder;this.json=json;this.clock=clock;this.metrics=metrics;this.notificationTopic=notificationTopic;
    }

    @Transactional
    public void payment(ConsumerRecord<String,String> record){
        var e=decoder.decode(record,EventDecoder.PAYMENT);
        once("payment-audit",e.eventId(),e.correlationId(),e.eventType(),record,()->{
            // REST remains the authoritative settlement command. Kafka is a durable,
            // correlated observation of verified capture/failure, never a second debit.
            var order=verifiedOrder(e);
            if("PaymentFailed".equals(e.eventType()))return "FAILED_ATTEMPT_OBSERVED";
            if(order.acceptedPaymentNumber()==null)return "AWAITING_REST_SETTLEMENT";
            return order.acceptedPaymentNumber().equals(e.data().get("paymentNumber"))
                    ?"CAPTURE_ASSOCIATED":"OTHER_CAPTURE_OBSERVED";
        });
    }

    private OrderTransactions.PaymentContext verifiedOrder(EventEnvelope e){
        OrderTransactions.PaymentContext order;
        try{order=orders.paymentContext(EventDecoder.orderNumber(e.data()));}
        catch(OrderException ex){if(ex.status()==404)throw EventDecoder.bad();throw ex;}
        if(order.customerId()!=EventDecoder.number(e.data(),"customerId")||
           order.amount().compareTo(EventDecoder.amount(e.data()))!=0||!order.currency().equals(e.data().get("currency")))
            throw EventDecoder.bad();
        return order;
    }

    @Transactional
    public void inventory(ConsumerRecord<String,String> record){
        var e=decoder.decode(record,Set.of("InventoryChanged"));
        once("inventory-audit",e.eventId(),e.correlationId(),e.eventType(),record,()->"STOCK_FACT_OBSERVED");
    }

    @Transactional
    public void routeNotification(ConsumerRecord<String,String> record,Set<String> allowed){
        var e=decoder.decode(record,allowed);
        once("notification-router",e.eventId(),e.correlationId(),e.eventType(),record,()->{
            if(!e.data().containsKey("orderNumber"))return "NOT_APPLICABLE";
            String order=EventDecoder.orderNumber(e.data());
            if(EventDecoder.PAYMENT.contains(e.eventType())||EventDecoder.ORDER.contains(e.eventType()))verifiedOrder(e);
            if("InventoryChanged".equals(e.eventType())&&
               !Set.of("STOCK_DEDUCTED","RESERVATION_RELEASED","RESERVATION_EXPIRED").contains(e.data().get("movementType")))
                return "NOT_APPLICABLE";
            // Stable event identity; enqueue and router receipt are one DB transaction.
            UUID id=UUID.nameUUIDFromBytes(("notification:"+e.eventId()).getBytes(StandardCharsets.UTF_8));
            outbox.append(id,notificationTopic,"NotificationRequested",order,order,order,
                    Map.of("orderNumber",order,"sourceEventId",e.eventId(),"sourceEventType",e.eventType()));
            return "NOTIFICATION_QUEUED";
        });
    }

    @Transactional
    public void deliverNotification(ConsumerRecord<String,String> record){
        var e=decoder.decode(record,Set.of("NotificationRequested"));
        once("notification-delivery",e.eventId(),e.correlationId(),e.eventType(),record,
                ()->"DELIVERED_LOCAL");
        // The durable receipt is the local delivery adapter. No external email/SMS
        // side effects occur; a future provider needs its own durable delivery job.
    }

    @Transactional
    public void learning(ConsumerRecord<String,String> record){
        String message=record.value();
        if(message==null||message.isBlank()||message.length()>65536)throw EventDecoder.bad();
        String id=record.topic()+":"+record.partition()+":"+record.offset(),type="STRING";
        if(message.stripLeading().startsWith("{")){
            try{
                var value=json.readTree(message);
                id=UUID.fromString(value.path("eventId").asText()).toString();
                if(!"PRODUCER_TEST".equals(value.path("eventType").asText())||
                   !value.path("message").isTextual()||value.path("message").asText().isBlank())throw EventDecoder.bad();
                java.time.Instant.parse(value.path("timestamp").asText());
                type="PRODUCER_TEST";
            }catch(RuntimeException ex){throw EventDecoder.bad();}
        }
        once("learning",id,id,type,record,()->"LEARNING_READ");
    }

    private void once(String consumer,String eventId,String correlation,String type,ConsumerRecord<String,String> record,Supplier<String> work){
        String key=consumer+":"+eventId; String fingerprint=hash(record.value());
        var existing=receipts.findById(key);
        if(existing.isPresent()){
            if(!fingerprint.equals(existing.get().fingerprint))throw new InvalidEventException("Event identity reused with different content");
            metrics.counter("s9.consumer.duplicate","consumer",consumer).increment();return;
        }
        // Insert and flush BEFORE work. A concurrent duplicate must roll back the
        // whole transaction; on retry it sees the committed receipt.
        var receipt=new ProcessedEvent(); receipt.id=key;receipt.consumerName=consumer;
        receipt.eventId=eventId; receipt.correlationId=correlation; receipt.eventType=type;
        receipt.fingerprint=fingerprint;receipt.outcome="PROCESSING";receipt.sourceTopic=record.topic();
        receipt.sourcePartition=record.partition();receipt.sourceOffset=record.offset();receipt.processedAt=clock.instant();
        em.persist(receipt);em.flush();receipt.outcome=work.get();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){
                metrics.counter("s9.consumer.processed","consumer",consumer).increment();
                org.slf4j.LoggerFactory.getLogger(EventProcessor.class).info("Kafka processed consumer={}, type={}, partition={}, offset={}, outcome={}",
                    consumer,type,record.partition(),record.offset(),receipt.outcome);
            }
        });
    }
    private static String hash(String payload){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}
    }
}
