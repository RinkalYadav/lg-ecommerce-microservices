package com.lg.ecommerce.inventory.dto.response;

import java.util.List;
public record BatchResponse(boolean allAvailable,List<AvailabilityResponse> items){}
