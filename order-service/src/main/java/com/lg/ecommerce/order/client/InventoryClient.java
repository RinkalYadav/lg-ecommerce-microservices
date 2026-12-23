package com.lg.ecommerce.order.client;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lg.ecommerce.order.exception.OrderException;
import com.lg.ecommerce.order.security.InventoryTokens;
import com.lg.ecommerce.order.service.OrderKeys;
import java.time.*;
import java.util.*;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import tools.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
@Component
public class InventoryClient {
 private final RestClient client;private final InventoryTokens tokens;private final DownstreamErrors errors;private final ObjectMapper json;private final MeterRegistry meters;
 public InventoryClient(@LoadBalanced RestClient.Builder builder,InventoryTokens tokens,DownstreamErrors errors,ObjectMapper json,MeterRegistry meters){client=builder.clone().baseUrl("http://inventory-service").build();this.tokens=tokens;this.errors=errors;this.json=json;this.meters=meters;}
 public record Requested(long productId,int quantity){}
 public record BatchRequest(List<Requested> items){}
 @JsonIgnoreProperties(ignoreUnknown=true) public record Availability(Long productId,Integer requestedQuantity,Boolean available,String availabilityStatus){}
 @JsonIgnoreProperties(ignoreUnknown=true) public record Batch(Boolean allAvailable,List<Availability> items){}
 public record Intent(long productId,int quantity,String referenceId,long requesterId){}
 @JsonIgnoreProperties(ignoreUnknown=true) public record Reservation(UUID reservationId,Long productId,String referenceId,Integer quantity,String status,LocalDateTime expiresAt){
  public Instant expiry(){return expiresAt.toInstant(ZoneOffset.UTC);}
 }
 @JsonIgnoreProperties(ignoreUnknown=true) public record AbortMarker(Boolean reservationAborted,Long productId,Integer quantity,String referenceId,Long requesterId){}
 public record AbortResult(boolean sealed,Reservation reservation){}
 private static final String BASE="/api/inventory/internal/reservations";
 public void availability(List<Requested> lines,String bearer){
  long start=System.nanoTime();
  try{
   Batch b=client.post().uri("/api/inventory/availability/batch").headers(h->h.setBearerAuth(bearer)).body(new BatchRequest(lines)).retrieve().body(Batch.class);
   if(b==null||b.allAvailable()==null||b.items()==null||b.items().size()!=lines.size())throw errors.unavailable("Inventory");
   Map<Long,Integer> expected=new HashMap<>();for(var l:lines)expected.put(l.productId(),l.quantity());
   for(var a:b.items()){
    if(a==null||a.productId()==null||a.requestedQuantity()==null||!Objects.equals(expected.remove(a.productId()),a.requestedQuantity())||a.available()==null||
      a.availabilityStatus()==null||!Set.of("IN_STOCK","OUT_OF_STOCK","NOT_INITIALIZED").contains(a.availabilityStatus())||a.available()!=a.availabilityStatus().equals("IN_STOCK"))throw errors.unavailable("Inventory");
   }
   if(!expected.isEmpty()||b.allAvailable()!=b.items().stream().allMatch(a->Boolean.TRUE.equals(a.available())))throw errors.unavailable("Inventory");
   if(!b.allAvailable()){meters.counter("order.stock.conflicts","result","preflight").increment();throw OrderException.conflict("Insufficient or uninitialized stock");}
  }catch(RestClientResponseException e){if(e.getStatusCode().value()==404||e.getStatusCode().value()==409)throw OrderException.conflict("Product or stock unavailable");throw errors.unavailable("Inventory");}
   catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
  finally{timed("availability",start);}
 }
 public Reservation reserve(Intent i){
  long start=System.nanoTime();
  try{
   var r=client.post().uri(BASE).headers(h->{h.setBearerAuth(tokens.token("inventory:reserve"));h.set("Idempotency-Key",OrderKeys.reserveKey(i.referenceId()));}).body(i).retrieve().body(Reservation.class);
   meters.counter("order.reservation","result","success").increment();return checked(r,i,null);
  }catch(RestClientResponseException e){meters.counter("order.reservation","result","failure").increment();if(Set.of(400,404,409).contains(e.getStatusCode().value()))throw OrderException.conflict("Stock reservation rejected");throw errors.unavailable("Inventory");}
   catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
  finally{timed("reserve",start);}
 }
 public AbortResult abort(Intent i){
  long start=System.nanoTime();
  try{
   var r=client.post().uri(BASE+"/abort").headers(h->{h.setBearerAuth(tokens.token("inventory:release"));h.set("Idempotency-Key",OrderKeys.reserveKey(i.referenceId()));}).body(i).retrieve().body(Reservation.class);
   return new AbortResult(false,checked(r,i,null));
  }catch(RestClientResponseException e){
   if(e.getStatusCode().value()==409){
    try{var m=json.readValue(e.getResponseBodyAsString(),AbortMarker.class);
     if(m!=null&&Boolean.TRUE.equals(m.reservationAborted())&&Objects.equals(m.productId(),i.productId())&&Objects.equals(m.quantity(),i.quantity())&&Objects.equals(m.referenceId(),i.referenceId())&&Objects.equals(m.requesterId(),i.requesterId()))return new AbortResult(true,null);
    }catch(RuntimeException ignored){}
   }
   throw errors.unavailable("Inventory");
  }catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
  finally{timed("abort",start);}
 }
 public Reservation read(Intent i,UUID id){
  long start=System.nanoTime();
  try{return checked(client.get().uri(BASE+"/{id}",id).headers(h->h.setBearerAuth(tokens.token("inventory:read"))).retrieve().body(Reservation.class),i,id);}
  catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
  finally{timed("read",start);}
 }
 public Reservation transition(Intent i,UUID id,boolean confirm){
  long start=System.nanoTime();
  try{
   client.post().uri(BASE+"/{id}/"+(confirm?"confirm":"release"),id).headers(h->{h.setBearerAuth(tokens.token(confirm?"inventory:confirm":"inventory:release"));h.set("Idempotency-Key",confirm?OrderKeys.confirmKey(i.referenceId()):OrderKeys.releaseKey(i.referenceId()));}).retrieve().toBodilessEntity();
  }catch(RestClientResponseException e){if(e.getStatusCode().value()!=409)throw errors.unavailable("Inventory");}
   catch(RestClientException|IllegalStateException e){throw errors.unavailable("Inventory");}
  finally{timed(confirm?"confirm":"release",start);}
  // Original response may be stale replay, and 409 may have committed expiration.
  return read(i,id);
 }
 private Reservation checked(Reservation r,Intent i,UUID id){
  if(r==null||r.reservationId()==null||(id!=null&&!id.equals(r.reservationId()))||!Objects.equals(r.productId(),i.productId())||!Objects.equals(r.quantity(),i.quantity())||!Objects.equals(r.referenceId(),i.referenceId())||r.expiresAt()==null||r.status()==null||!Set.of("RESERVED","RELEASED","EXPIRED","CONFIRMED").contains(r.status()))throw errors.unavailable("Inventory");
  return r;
 }
 private void timed(String operation,long start){meters.timer("order.downstream.duration","service","inventory","operation",operation).record(System.nanoTime()-start,java.util.concurrent.TimeUnit.NANOSECONDS);}
}
