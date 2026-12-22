package com.lg.ecommerce.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
public record BatchRequest(@NotNull @Size(min=1,max=50) List<@NotNull @Valid AvailabilityItem> items){}
