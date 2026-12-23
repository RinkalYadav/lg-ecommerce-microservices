package com.lg.ecommerce.order.dto;
import com.lg.ecommerce.order.enums.*;
import java.time.Instant;
public record HistoryEntry(OrderStatus previousStatus,OrderStatus newStatus,String reasonCode,ActorType actorType,Long actorId,Instant createdAt){}
