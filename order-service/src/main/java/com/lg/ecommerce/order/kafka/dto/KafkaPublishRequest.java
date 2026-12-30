package com.lg.ecommerce.order.kafka.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record KafkaPublishRequest(

        @Size(max = 100)
        String key,

        @NotBlank
        @Size(max = 1000)
        String message

) {
}