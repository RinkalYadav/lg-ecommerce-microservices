-- Sprint 9: widen existing Kafka outbox payload columns.
ALTER TABLE lg_ecommerce_inventory.s9_outbox
MODIFY COLUMN payload LONGTEXT NOT NULL;

ALTER TABLE lg_ecommerce_order.s9_outbox
MODIFY COLUMN payload LONGTEXT NOT NULL;

ALTER TABLE lg_ecommerce_payment.s9_outbox
MODIFY COLUMN payload LONGTEXT NOT NULL;
