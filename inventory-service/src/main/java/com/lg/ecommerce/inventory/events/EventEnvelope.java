package com.lg.ecommerce.inventory.events;

import java.util.Map;

/** Versioned wire envelope. Only explicitly allowlisted business facts enter data. */
public record EventEnvelope(String eventId, String eventType, int schemaVersion,
        String aggregateId, String correlationId, String timestamp, Map<String,Object> data) {}
