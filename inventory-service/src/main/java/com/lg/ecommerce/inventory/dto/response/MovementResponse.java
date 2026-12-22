package com.lg.ecommerce.inventory.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;
import com.lg.ecommerce.inventory.enums.StockMovementType;
public record MovementResponse(UUID movementId,StockMovementType movementType,int quantity,int previousTotalQuantity,int newTotalQuantity,int previousReservedQuantity,int newReservedQuantity,String referenceId,UUID reservationId,String performedBy,String reason,LocalDateTime createdAt){}
