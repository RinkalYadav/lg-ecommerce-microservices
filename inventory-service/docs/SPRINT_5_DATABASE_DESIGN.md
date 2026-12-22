# Database design
Independent schema lg_ecommerce_inventory. No cross-schema foreign keys.
| Table | Purpose / constraints |
|---|---|
| inventory | generated id PK, unique immutable product_id, immutable seller_id, total_quantity, reserved_quantity, version, created_at, updated_at; seller index; CHECK total >= reserved >= 0 and positive IDs |
| stock_reservations | generated id PK, unique UUID reservation_id, local inventory FK, reference_id (100), requester_id, trusted_caller, positive quantity, enum status, expires_at, confirmed_at, released_at, created_at, updated_at, version; unique inventory_id + requester_id + reference_id; status/expiry index |
| stock_movements | generated id PK, unique movement UUID, local inventory FK, movement type, quantity, prior/new total and reserved, reference, reservation UUID, actor, reason, created_at; inventory/created_at index; append-only API and Hibernate immutable entity |
| inventory_operations | generated id PK, operation type, requester identity, SHA-256 key hash, fingerprint, HTTP result status, response snapshot LOB, creation timestamp; composite unique caller/type/hash |
Relationships: Inventory one-to-many Reservation, Inventory one-to-many Movement. Reservations and movements hold lazy local ManyToOne, no cascade delete. Movement actor stored on audit record; public API does not expose customer identified details. Entity timestamps are UTC LocalDateTime with microsecond transaction clock precision.
Bootstrap uses Hibernate ddl-auto=update matching Sprint 4. Inspect generated schema, FK/unique/index/CHECK constraints with SHOW CREATE TABLE and verify MySQL 8+ InnoDB. Production must use audited versioned migrations (Flyway/Liquibase), validated DDL, collation policy (business reference uses DB collation), backup/rollback and least-privilege database grants. No migration run against any real DB here.
