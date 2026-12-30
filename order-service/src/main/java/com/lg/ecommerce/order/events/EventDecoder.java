package com.lg.ecommerce.order.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class EventDecoder {
    public static final Set<String> ORDER=Set.of("OrderCreated","OrderConfirmed","OrderCancelled","OrderExpired");
    public static final Set<String> PAYMENT=Set.of("PaymentSucceeded","PaymentFailed");
    private final ObjectMapper json;
    public EventDecoder(ObjectMapper json){this.json=json;}
    public EventEnvelope decode(ConsumerRecord<String,String> record,Set<String> types){
        try {
            if(record.value()==null || record.value().length()>65536) throw bad();
            var e=json.readValue(record.value(),EventEnvelope.class);
            if(e==null||e.schemaVersion()!=1||!types.contains(e.eventType())||e.data()==null) throw bad();
            UUID.fromString(e.eventId()); Instant.parse(e.timestamp());
            if(e.aggregateId()==null||e.aggregateId().isBlank()||e.aggregateId().length()>100||
               e.correlationId()==null||e.correlationId().isBlank()||e.correlationId().length()>100) throw bad();
            var d=e.data();
            if(ORDER.contains(e.eventType())||PAYMENT.contains(e.eventType())){
                String order=orderNumber(d);
                if(!order.equals(record.key())||!order.equals(e.correlationId()))throw bad();
                if(number(d,"customerId")<=0||amount(d).signum()<0||!"INR".equals(d.get("currency")))throw bad();
                if(ORDER.contains(e.eventType())){
                    String expected=switch(e.eventType()){
                        case "OrderCreated"->"PENDING_PAYMENT";case "OrderConfirmed"->"CONFIRMED";
                        case "OrderCancelled"->"CANCELLED";case "OrderExpired"->"EXPIRED";default->throw bad();
                    };
                    if(!order.equals(e.aggregateId())||!expected.equals(d.get("status")))throw bad();
                }else{
                    String payment=text(d,"paymentNumber");
                    if(!payment.matches("PAY-[A-F0-9]{32}")||!payment.equals(e.aggregateId())||amount(d).signum()<=0||
                       !(e.eventType().equals("PaymentSucceeded")?"CAPTURE_VERIFIED":"ATTEMPT_FAILED").equals(d.get("outcome")))throw bad();
                }
            }else if("InventoryChanged".equals(e.eventType())){
                long product=number(d,"productId"), total=number(d,"total"),reserved=number(d,"reserved"),available=number(d,"available");
                long prior=number(d,"previousTotal"),priorReserved=number(d,"previousReserved"),q=number(d,"quantity");
                if(product<=0||!Long.toString(product).equals(record.key())||!record.key().equals(e.aggregateId())||
                    total<0||total>Integer.MAX_VALUE||reserved<0||reserved>total||available!=total-reserved||
                    prior<0||prior>Integer.MAX_VALUE||priorReserved<0||priorReserved>prior||q<0||q>Integer.MAX_VALUE)throw bad();
                boolean valid=switch(text(d,"movementType")){
                    case "INITIAL_STOCK"->prior==0&&priorReserved==0&&total==q&&reserved==0;
                    case "STOCK_ADDED"->total-prior==q&&reserved==priorReserved;
                    case "STOCK_REMOVED"->prior-total==q&&reserved==priorReserved;
                    case "STOCK_RESERVED"->total==prior&&reserved-priorReserved==q;
                    case "STOCK_DEDUCTED"->prior-total==q&&priorReserved-reserved==q;
                    case "RESERVATION_RELEASED","RESERVATION_EXPIRED"->total==prior&&priorReserved-reserved==q;
                    default->false;
                };
                if(!valid)throw bad();
                if(Set.of("STOCK_RESERVED","STOCK_DEDUCTED","RESERVATION_RELEASED","RESERVATION_EXPIRED").contains(d.get("movementType")))
                    UUID.fromString(text(d,"reservationId"));
                if(d.containsKey("orderNumber")&&!orderNumber(d).equals(e.correlationId()))throw bad();
            }else if("NotificationRequested".equals(e.eventType())){
                UUID.fromString(text(d,"sourceEventId"));
                if(!Set.of("OrderCreated","OrderConfirmed","OrderCancelled","OrderExpired","PaymentSucceeded","PaymentFailed","InventoryChanged").contains(text(d,"sourceEventType"))||
                   !orderNumber(d).equals(e.aggregateId())||!e.aggregateId().equals(record.key())||!e.aggregateId().equals(e.correlationId()))throw bad();
            }else throw bad();
            return e;
        }catch(InvalidEventException ex){throw ex;}
        catch(RuntimeException ex){throw bad();}
    }
    static String text(Map<String,Object> d,String key){
        if(!(d.get(key) instanceof String s)||s.isBlank())throw bad();
        return s;
    }
    static long number(Map<String,Object> d,String key){
        if(!(d.get(key) instanceof Number n))throw bad();
        try{return new BigDecimal(n.toString()).longValueExact();}catch(RuntimeException e){throw bad();}
    }
    static BigDecimal amount(Map<String,Object> d){
        var a=new BigDecimal(text(d,"amount"));if(a.scale()>2||a.precision()>18)throw bad();return a;
    }
    static String orderNumber(Map<String,Object> d){
        String n=text(d,"orderNumber"); if(!n.matches("LG-[0-9]{8}-[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}"))throw bad(); return n;
    }
    static InvalidEventException bad(){return new InvalidEventException("Invalid event contract or correlation");}
}
