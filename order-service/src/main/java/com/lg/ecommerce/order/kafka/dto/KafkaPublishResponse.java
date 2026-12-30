package com.lg.ecommerce.order.kafka.dto;

public record KafkaPublishResponse(
        String status,
        String topic,
        int partition,
        long offset,
        String key
) {
}