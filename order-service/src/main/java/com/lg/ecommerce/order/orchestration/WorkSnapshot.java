package com.lg.ecommerce.order.orchestration;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.client.InventoryClient;
import java.time.Instant;
import java.util.*;
public record WorkSnapshot(long orderId,long customerId,WorkAction action,String token,List<Line> lines){
 public record Line(long localId,long productId,int quantity,String referenceId,String reservationId,ReservationState state,Instant expiresAt){
  public InventoryClient.Intent intent(long customer){return new InventoryClient.Intent(productId,quantity,referenceId,customer);}
  public UUID externalId(){return UUID.fromString(reservationId);}
  public boolean noHold(){return state==ReservationState.RELEASED||state==ReservationState.EXPIRED||state==ReservationState.NO_HOLD;}
 }
}
