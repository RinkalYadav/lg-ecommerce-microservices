package com.lg.ecommerce.inventory.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AvailabilityResponse(long productId,Boolean inStock,Integer requestedQuantity,Boolean available,String availabilityStatus){}
