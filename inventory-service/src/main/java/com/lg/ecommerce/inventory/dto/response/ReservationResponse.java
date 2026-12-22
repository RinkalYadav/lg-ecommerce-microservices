package com.lg.ecommerce.inventory.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;
import com.lg.ecommerce.inventory.enums.ReservationStatus;
public record ReservationResponse(UUID reservationId,Long productId,String referenceId,int quantity,ReservationStatus status,LocalDateTime expiresAt,LocalDateTime createdAt,LocalDateTime confirmedAt,LocalDateTime releasedAt){}
