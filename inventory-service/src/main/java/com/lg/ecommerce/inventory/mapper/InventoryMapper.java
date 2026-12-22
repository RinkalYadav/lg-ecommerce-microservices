package com.lg.ecommerce.inventory.mapper;

import com.lg.ecommerce.inventory.entity.*;
import com.lg.ecommerce.inventory.dto.response.*;
public final class InventoryMapper {
    private InventoryMapper(){}
    public static InventoryResponse inventory(Inventory i){return new InventoryResponse(i.getId(),i.getProductId(),i.getSellerId(),i.getTotalQuantity(),i.getReservedQuantity(),i.getAvailableQuantity(),i.getCreatedAt(),i.getUpdatedAt());}
    public static ReservationResponse reservation(StockReservation r){return new ReservationResponse(r.getReservationId(),r.getInventory().getProductId(),r.getReferenceId(),r.getQuantity(),r.getStatus(),r.getExpiresAt(),r.getCreatedAt(),r.getConfirmedAt(),r.getReleasedAt());}
    public static MovementResponse movement(StockMovement m){String actor=m.getPerformedBy().startsWith("service:")?m.getPerformedBy():m.getPerformedBy().equals("scheduler")?"scheduler":"account";
        return new MovementResponse(m.getMovementId(),m.getMovementType(),m.getQuantity(),m.getPreviousTotalQuantity(),m.getNewTotalQuantity(),m.getPreviousReservedQuantity(),m.getNewReservedQuantity(),m.getReferenceId(),m.getReservationId(),actor,m.getReason(),m.getCreatedAt());}
}
