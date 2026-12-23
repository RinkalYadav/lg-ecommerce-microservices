package com.lg.ecommerce.order.service;
import com.lg.ecommerce.order.enums.*;
import com.lg.ecommerce.order.exception.OrderException;
import java.util.Set;
public final class OrderStateMachine {
 private OrderStateMachine(){}
 public static OrderStatus active(WorkAction a){return switch(a){case RESERVE->OrderStatus.RESERVING_STOCK;case COMPENSATE->OrderStatus.COMPENSATING;case CANCEL->OrderStatus.CANCELLING;case EXPIRE->OrderStatus.EXPIRING;case CONFIRM->OrderStatus.CONFIRMING;};}
 public static OrderStatus terminal(WorkAction a){return switch(a){case RESERVE->OrderStatus.PENDING_PAYMENT;case COMPENSATE->OrderStatus.FAILED;case CANCEL->OrderStatus.CANCELLED;case EXPIRE->OrderStatus.EXPIRED;case CONFIRM->OrderStatus.CONFIRMED;};}
 public static void require(OrderStatus from,OrderStatus to,WorkAction action){
  boolean ok=switch(from){
   case CREATED->Set.of(OrderStatus.RESERVING_STOCK,OrderStatus.FAILED).contains(to);
   case RESERVING_STOCK->Set.of(OrderStatus.PENDING_PAYMENT,OrderStatus.COMPENSATING,OrderStatus.RECOVERY_REQUIRED).contains(to);
   case PENDING_PAYMENT->Set.of(OrderStatus.CANCELLING,OrderStatus.EXPIRING,OrderStatus.CONFIRMING).contains(to);
   case COMPENSATING,CANCELLING,EXPIRING,CONFIRMING->action!=null&&from==active(action)&&(to==terminal(action)||to==OrderStatus.RECOVERY_REQUIRED);
   case RECOVERY_REQUIRED->action!=null&&to==active(action);
   default->false;
  };
  if(!ok)throw OrderException.conflict("Illegal order status transition");
 }
}
