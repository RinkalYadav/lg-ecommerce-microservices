-- Optional review/installation DDL. Existing Hibernate ddl-auto=update creates these tables.
-- Run only against LOCAL development databases; no existing tables are altered.
CREATE TABLE IF NOT EXISTS lg_ecommerce_order.s9_outbox (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 event_id VARCHAR(36) NOT NULL, event_type VARCHAR(64) NOT NULL,
 topic VARCHAR(150) NOT NULL, aggregate_id VARCHAR(100) NOT NULL,
 message_key VARCHAR(100) NOT NULL, payload LONGTEXT NOT NULL,
 created_at DATETIME(6) NOT NULL, status VARCHAR(12) NOT NULL,
 next_attempt_at DATETIME(6) NOT NULL, attempts INT NOT NULL,
 published_at DATETIME(6) NULL,
 UNIQUE KEY uk_s9_event_id(event_id),
 KEY idx_s9_due(status,next_attempt_at,id),
 KEY idx_s9_aggregate(topic,aggregate_id,id,status)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS lg_ecommerce_payment.s9_outbox LIKE lg_ecommerce_order.s9_outbox;
CREATE TABLE IF NOT EXISTS lg_ecommerce_inventory.s9_outbox LIKE lg_ecommerce_order.s9_outbox;
CREATE TABLE IF NOT EXISTS lg_ecommerce_order.s9_processed_event (
 id VARCHAR(180) PRIMARY KEY, consumer_name VARCHAR(64) NOT NULL,
 event_id VARCHAR(100) NOT NULL, correlation_id VARCHAR(100) NOT NULL,
 event_type VARCHAR(64) NOT NULL, fingerprint VARCHAR(64) NOT NULL,
 outcome VARCHAR(64) NOT NULL, source_topic VARCHAR(150) NOT NULL,
 source_partition INT NOT NULL, source_offset BIGINT NOT NULL,
 processed_at DATETIME(6) NOT NULL,
 KEY idx_s9_receipt_correlation(correlation_id,consumer_name),
 KEY idx_s9_receipt_event(event_id)
) ENGINE=InnoDB;
