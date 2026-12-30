package com.lg.ecommerce.order.kafka.dto;

import java.util.UUID;

public record KafkaTestEvent(
        UUID eventId,
        String eventType,
        String message,
        String timestamp
) {
}