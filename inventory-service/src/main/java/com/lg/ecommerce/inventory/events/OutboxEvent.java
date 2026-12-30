package com.lg.ecommerce.inventory.events;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name="s9_outbox", uniqueConstraints=@UniqueConstraint(name="uk_s9_event_id",columnNames="event_id"),
    indexes={@Index(name="idx_s9_due",columnList="status,next_attempt_at,id"),
             @Index(name="idx_s9_aggregate",columnList="topic,aggregate_id,id,status")})
public class OutboxEvent {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) public Long id;
    @Column(name="event_id",nullable=false,length=36,updatable=false) public String eventId;
    @Column(nullable=false,length=64,updatable=false) public String eventType;
    @Column(nullable=false,length=150,updatable=false) public String topic;
    @Column(name="aggregate_id",nullable=false,length=100,updatable=false) public String aggregateId;
    @Column(nullable=false,length=100,updatable=false) public String messageKey;
    @Lob
    @Column(
            columnDefinition = "LONGTEXT",
            nullable = false,
            updatable = false
    )
    public String payload;
    @Column(nullable=false,updatable=false) public Instant createdAt;
    @Column(nullable=false,length=12) public String status;
    @Column(name="next_attempt_at",nullable=false) public Instant nextAttemptAt;
    @Column(nullable=false) public int attempts;
    public Instant publishedAt;

    protected OutboxEvent() {}
    OutboxEvent(EventEnvelope event,String topic,String key,String payload,Instant now) {
        this.eventId=event.eventId(); this.eventType=event.eventType();
        this.topic=topic; this.aggregateId=event.aggregateId(); this.messageKey=key;
        this.payload=payload; this.createdAt=now; this.nextAttemptAt=now;
        this.status="PENDING";
    }
}
