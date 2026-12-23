package com.lg.ecommerce.order.mapper;
import com.lg.ecommerce.order.dto.*;
import com.lg.ecommerce.order.entity.*;
public final class OrderMapper {
 private OrderMapper(){}
 public static long quantity(CustomerOrder o){return o.items.stream().mapToLong(i->i.quantity).sum();}
 public static CheckoutReply checkout(CustomerOrder o,String message){return new CheckoutReply(o.orderNumber,o.status,o.paymentStatus,o.totalAmount,o.currency,quantity(o),o.reservationExpiresAt,message);}
 public static OrderDetails details(CustomerOrder o){return new OrderDetails(o.orderNumber,o.status,o.paymentStatus,o.sourceCartId,o.sourceCartVersion,
  o.items.stream().map(i->new OrderDetails.Item(i.productId,i.sellerId,i.productName,i.sku,i.quantity,i.unitPrice,i.lineTotal,i.currency)).toList(),
  o.shippingAddress.dto(),o.subtotal,o.totalAmount,o.currency,quantity(o),o.reservationExpiresAt,o.createdAt,o.updatedAt,o.cancelledAt);}
 public static OrderPage.Summary summary(CustomerOrder o){return new OrderPage.Summary(o.orderNumber,o.status,o.paymentStatus,o.totalAmount,o.currency,o.createdAt,o.reservationExpiresAt);}
 public static HistoryEntry history(OrderStatusHistory h){return new HistoryEntry(h.previousStatus,h.newStatus,h.reasonCode,h.actorType,h.actorId,h.createdAt);}
}
