package com.lg.ecommerce.inventory.events;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.ObjectMapper;

@Service
public class OutboxWriter {
    private final OutboxRepository rows;
    private final ObjectMapper json;
    private final Clock clock;
    public OutboxWriter(OutboxRepository rows,ObjectMapper json,Clock clock) {
        this.rows=rows; this.json=json; this.clock=clock;
    }

    /** The domain transaction owns the event; there is no Kafka I/O here. */
    @Transactional(propagation=Propagation.MANDATORY)
    public void append(UUID id,String topic,String type,String aggregate,String key,String correlation,Map<String,Object> data) {
        if(rows.existsByEventId(id.toString())) return;
        var now=clock.instant();
        var event=new EventEnvelope(id.toString(),type,1,aggregate,correlation,now.toString(),Map.copyOf(data));
        rows.save(new OutboxEvent(event,topic,key,json.writeValueAsString(event),now));
    }
}
