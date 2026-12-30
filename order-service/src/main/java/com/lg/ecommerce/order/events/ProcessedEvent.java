package com.lg.ecommerce.order.events;

import jakarta.persistence.*;
import java.time.Instant;
@Entity
@Table(name="s9_processed_event",indexes={@Index(name="idx_s9_receipt_correlation",columnList="correlation_id,consumer_name"),
        @Index(name="idx_s9_receipt_event",columnList="event_id")})
public class ProcessedEvent {
    @Id @Column(length=180) public String id;
    @Column(name="consumer_name",nullable=false,length=64) public String consumerName;
    @Column(name="event_id",nullable=false,length=100) public String eventId;
    @Column(name="correlation_id",nullable=false,length=100) public String correlationId;
    @Column(nullable=false,length=64) public String eventType;
    @Column(nullable=false,length=64) public String fingerprint;
    @Column(nullable=false,length=64) public String outcome;
    @Column(nullable=false,length=150) public String sourceTopic;
    @Column(nullable=false) public int sourcePartition;
    @Column(nullable=false) public long sourceOffset;
    @Column(nullable=false) public Instant processedAt;
    protected ProcessedEvent(){}
}
