package com.lg.ecommerce.inventory.dto.response;

import java.time.LocalDateTime;
public record InventoryResponse(Long id,Long productId,Long sellerId,int totalQuantity,int reservedQuantity,int availableQuantity,LocalDateTime createdAt,LocalDateTime updatedAt){}
