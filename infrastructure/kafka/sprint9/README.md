# Sprint 9 — Kafka event-driven architecture (LG-161 to LG-166)

Implementation delivery for the supplied Sprint 9 source/config archives. LG-159 and LG-160 stay intact. Java 17, Spring Boot 4.1.1, Spring Cloud 2025.1.3, Jackson 3 and Boot-managed Spring Kafka versions are retained. Apache Kafka 4.4.0 is already installed. No new broker, storage format, database rename, gateway routes or external notification provider.

**Validation status:** Code and tests are delivered; Maven, Windows Kafka, local MySQL and Razorpay sandbox were not available in the authoring environment. Apply and run the checks below before merging or calling the sprint complete. Do not run tests against live development schemas.

## Architecture and Jira scope

| Jira | Implementation |
|---|---|
| LG-161 | Order Service learning listener (dev only), String deserializers, JSON via Jackson, ConsumerRecord metadata, per-record offset ack, groups, receipt/dedup |
| LG-162 | OrderCreated after checkout has fully reserved inventory and commits PENDING_PAYMENT; terminal order events after transition |
| LG-163 | Verified PaymentSucceeded and PaymentFailed (failed attempt, not necessarily terminal order); durable Order Service payment audit |
| LG-164 | InventoryChanged per committed movement, preserving the existing inventory locks and idempotency |
| LG-165 | Independent router emits NotificationRequested; local delivery adapter persists DELIVERED_LOCAL receipt |
| LG-166 | Bounded publisher retries/parking, bounded consumer processing retries then DLT, durable dedup and monitoring |

```mermaid
flowchart LR
  C[Cart snapshot] --> O[Order checkout transaction]
  O -->|REST reservation| I[Inventory transaction]
  I --> IO[Inventory outbox]
  O --> OO[Order outbox]
  P[Verified payment transaction] --> PO[Payment outbox]
  P -->|Existing idempotent REST settlement| O
  IO --> K[Kafka topics]
  OO --> K
  PO --> K
  K --> A[Order payment and inventory audit]
  K --> R[Notification router]
  R -->|DB receipt and outbox transaction| NO[Notification outbox]
  NO --> N[Notification topic]
  N --> D[Local delivery receipt]
  K -. failed records .-> L[Matching DLT]
```

The existing commands remain synchronous where immediate stock reservation and settlement guarantees matter. Events communicate already committed business facts asynchronously. Payment consumer intentionally does not call capture: REST remains authoritative. A capture may be reported before REST settlement is complete, or require refund review; the event is not proof of order confirmation. Inventory consumer never deducts stock again. The notification adapter is a persist-only local receipt, not an email/SMS sender. A production adapter would require an external delivery job with its own idempotency and retry policy.

## Contracts

All business messages use one JSON envelope, e.g.:

```json
{
  "eventId":"55b28c3e-c5f1-43d5-9125-23b71b109c87",
  "eventType":"OrderCreated",
  "schemaVersion":1,
  "aggregateId":"LG-20261230-12345678-1234-1234-1234-123456789ABC",
  "correlationId":"LG-20261230-12345678-1234-1234-1234-123456789ABC",
  "timestamp":"2026-12-30T10:00:00Z",
  "data":{"orderNumber":"LG-20261230-12345678-1234-1234-1234-123456789ABC","customerId":20,"amount":"25000.00","currency":"INR","status":"PENDING_PAYMENT"}
}
```

- orders: OrderCreated, OrderConfirmed, OrderCancelled, OrderExpired; data above with actual status. Key = order number.
- payments: PaymentSucceeded: outcome CAPTURE_VERIFIED; PaymentFailed: outcome ATTEMPT_FAILED. Payload orderNumber, paymentNumber, customerId, decimal amount as string, currency, outcome. Key = order number; aggregate = payment number. Only provider-verified observations are emitted; deterministic ID per provider attempt/type (provider ID not exposed).
- inventory: InventoryChanged; productId, movementType, quantity, previousTotal, previousReserved, total, reserved, available, optional reservationId and orderNumber. Key/aggregate = product ID; correlation = canonical order number when available, otherwise product ID. Movement types INITIAL_STOCK, STOCK_ADDED, STOCK_REMOVED, STOCK_RESERVED, STOCK_DEDUCTED, RESERVATION_RELEASED, RESERVATION_EXPIRED.
- notifications: NotificationRequested; orderNumber, sourceEventId, sourceEventType. Key = order number, deterministic ID derived from source event ID.
- learning: existing LG-160 plain strings and PRODUCER_TEST JSON; no business processing, separate dev listener.
- No tokens, passwords, email, address, card data, gateway secrets or provider payment IDs in events. Restrict Kafka access in any nonlocal deployment.

## Topics and groups

All new sources use 3 partitions, replication factor 1, existing broker retention. Every source has a matching .DLT topic with at least as many partitions. Existing learning topic partition count stays unchanged.

| Topic | Consumer group |
|---|---|
| lg.orders.v1 | lg-notification-router-v1 |
| lg.payments.v1 | lg-order-payment-audit-v1; lg-notification-router-v1 |
| lg.inventory.v1 | lg-order-inventory-audit-v1; lg-notification-router-v1 |
| lg.notifications.v1 | lg-notification-delivery-v1 |
| lg160-producer-test | lg161-learning-v1 |

Kafka orders records within each partition, not across topics. Same key on a fixed partition count routes consistently. A group shares partitions among its members; extra members beyond partition count are idle. A different group sees its own copy. Rebalance transfers partition ownership; committed offsets are the next position, not a count across all partitions. Consumers use record acknowledgement after the transaction returns. If the DB commits and consumer crashes before ack, the same event can be redelivered.

## Important Java files and annotations

New package in each publisher: `<service>/src/main/java/com/lg/ecommerce/<service-name>/events/` (service-name is order, payment or inventory).
- EventEnvelope: immutable Java record and versioned JSON format.
- OutboxEvent, OutboxRepository: JPA table, unique event ID, pending index, row-level pessimistic lock and predecessor check.
- OutboxWriter: @Transactional(propagation=MANDATORY) requires caller's business transaction. No Kafka I/O. Rollback removes both business change and event.
- OutboxSender: @Transactional locks only outbox row and waits for Kafka acknowledgement before marking PUBLISHED. On failure increments attempt, applies exponential delay, parks when exhausted. After DB commit metrics count publication. Crash after broker ack and before status commit can cause duplicate publication; do not claim exactly-once.
- OutboxJob: @Scheduled polls DB in batches; separate scheduler prevents blocking existing reservation/recovery schedules. A parked or delayed predecessor blocks later events for that aggregate/topic. Retry only after investigating.
- OrderTransactions, PaymentTx, PaymentWorker, InventoryTransactions use existing transaction boundaries to append the event; no replacement of existing business logic.
- Order events package: EventDecoder validates schema, IDs, key/correlation, amount and stock invariants; InvalidEventException marks invalid messages as permanent.
- ProcessedEvent and repository: receipt identity consumer-name + event ID, payload fingerprint detects conflicting identity; DB primary key prevents concurrent duplicate work.
- EventProcessor: @Transactional persists receipt and flushes before side effect. Router creates notification outbox in same transaction; duplicate delivery logs nothing sensitive and returns safely.
- BusinessEventListeners: @KafkaListener groupId, concurrency and autoStartup configured. ConsumerRecord includes topic, partition, offset, key and value. LearningConsumer adds @Profile("dev").
- ConsumerErrorConfig: DefaultErrorHandler with FixedBackOff; invalid contracts skip retries; recoverer sends unchanged record to matching DLT partition, with Kafka error metadata; failed DLT publish must not acknowledge source. Ordinary transient error: initial execution plus 2 retries. If DLT itself is unavailable, recovery may repeat rather than lose data; stop affected listener/service and restore broker/DLT. Never auto-replay DLT to money/stock operations.

## 1. Apply both delivery patches on clean branches

Download the two patch files into Downloads. From IntelliJ PowerShell terminal:

```powershell
cd D:\Projects\lg-ecommerce-microservices
git status
git switch develop
git pull --ff-only origin develop
git switch -c feature/sprint-9-kafka-event-driven-architecture
git apply --check "$HOME\Downloads\sprint9-microservices.patch"
git apply "$HOME\Downloads\sprint9-microservices.patch"
git status --short
git diff --stat
```

Stop if status is not clean before switching or if patch --check fails. Send the error; do not overwrite files or use force. New files appear untracked until staged.

Separate config repository terminal:

```powershell
cd D:\Projects\lg-ecommerce-config-repository
git status
git switch main
git pull --ff-only origin main
git switch -c feature/sprint-9-kafka-config
git apply --check "$HOME\Downloads\sprint9-config.patch"
git apply "$HOME\Downloads\sprint9-config.patch"
git diff
```

Config changes only inventory-service.properties, order-service.properties, payment-service.properties. Existing config values and secrets placeholders preserved. Commit/push config, create PR targeting **main**, merge after review. No secrets in Git.

```powershell
git add inventory-service.properties order-service.properties payment-service.properties
git diff --cached --stat
git commit -m "feat(sprint-9): configure Kafka event publishers and consumers"
git push -u origin feature/sprint-9-kafka-config
```

Config PR description: Adds opt-in publishers, consumer groups, topics, serializers and bounded delivery/retry configuration for LG-161–166. Existing service settings and LG-160 dev security preserved. No credentials committed.

## 2. Test before runtime

In microservices root, run tests sequentially, stop on failure. Existing LG160 test configuration and ordinary tests point at isolated or unreachable Kafka with publishers/listeners disabled; the new integration test uses its own embedded broker. Stop Config Server during ordinary tests if it interferes with test configuration.

```powershell
cd D:\Projects\lg-ecommerce-microservices
mvn -f order-service/pom.xml clean test
mvn -f inventory-service/pom.xml clean test
mvn -f payment-service/pom.xml clean test
mvn -f cart-service/pom.xml clean test
mvn -f product-service/pom.xml clean test
mvn -f user-service/pom.xml clean test
mvn -f api-gateway/pom.xml clean test
mvn -f config-server/pom.xml clean test
mvn -f eureka-server/pom.xml clean test
```

New tests:
- Sprint9KafkaIntegrationTest: embedded broker, real checkout with test doubles for downstreams, notification outbox and receipt, replay, simulated correlated payment success/failure (no settlement), inventory fact, listener restart/offsets, malformed record DLT.
- Sprint9OutboxRecoveryTest: broker send failure simulation, retry/park/requeue and predecessor ordering.
- AbstractOrderConcurrencyCases: durable duplicate receipt race, failed checkout event absence and rollback. Runs with existing H2 and isolated MySQL subclasses.
- AbstractPaymentCases: verified capture and failed attempt outbox dedup with existing gateway test fixtures; H2 and isolated MySQL subclasses.
- InventoryIntegrationTest: stock movement/event invariant and duplicate replay checks.

Existing MySQL concurrency tests (schemas deliberately unchanged):
- lg_ecommerce_inventory_sprint5_test / InventoryMySqlConcurrencyTest
- lg_ecommerce_order_sprint7_test / OrderMySqlConcurrencyTest
- lg_ecommerce_payment_sprint8_test / PaymentMySqlConcurrencyTest
Use dedicated non-root accounts already provisioned for those schemas. Test schema ddl-auto=create-drop may remove test tables. Never supply production/development schema URLs. In root PowerShell, repeat per service:

```powershell
$env:ORDER_MYSQL_TEST='true'
$env:ORDER_TEST_DB_USER=Read-Host 'Existing isolated order DB user'
$env:ORDER_TEST_DB_PASSWORD=[System.Net.NetworkCredential]::new('',(Read-Host 'Test DB password' -AsSecureString)).Password
mvn -f order-service/pom.xml "-Dtest=OrderMySqlConcurrencyTest" test
Remove-Item Env:ORDER_MYSQL_TEST,Env:ORDER_TEST_DB_USER,Env:ORDER_TEST_DB_PASSWORD
```

For inventory replace ORDER with INVENTORY, order-service with inventory-service and class with InventoryMySqlConcurrencyTest; for payment use PAYMENT, payment-service and PaymentMySqlConcurrencyTest. Record actual run/fail/error/skip totals. Optional dependency evidence: `mvn -f order-service/pom.xml dependency:tree "-Dincludes=org.springframework.kafka:*,org.apache.kafka:*"` (repeat other two).

## 3. Start Kafka and create topics

Do not reformat storage. In a dedicated PowerShell window start your existing broker (first ensure JAVA_HOME points to the actual JDK, not the earlier incorrect directory).

```powershell
cd D:\kafka
.\bin\windows\kafka-server-start.bat D:\Projects\lg-ecommerce-microservices\infrastructure\kafka\server.properties
```

If already running, leave it running. From microservices root:

```powershell
.\infrastructure\kafka\sprint9\create-topics.ps1
```

## 4. Database and runtime activation

Existing database names unchanged. The new additive tables are s9_outbox in each of order/payment/inventory and s9_processed_event in order. Existing Hibernate update creates them; optional schema.sql describes local DDL. No DROP or existing table rename. Back up before schema changes. Never run schema.sql on production or test schemas.

Start MySQL, Config Server 8888, Eureka 8761, then User 8081, Product 8082, Inventory 8083, Cart 8084, Order 8085, Payment 8086, Gateway 8080. Restart changed services after applying code/config. Keep existing environment variables and secrets in IntelliJ. In Edit Configurations > Modify options > Program arguments:
- Inventory and Payment: append `--events.publisher.enabled=true`.
- Order: use active profile dev for learning, append `--events.publisher.enabled=true --events.consumer.enabled=true --events.learning.enabled=true`.
- Keep the existing LG160 dev producer security settings exactly as before; do not enable its dev publishing endpoint unless testing it explicitly with the approved customer.
- Central config defaults are false for publishers/listeners to avoid surprise activation; outbox rows are still written on valid business events. Activate all three publishers and order consumers together after topics exist. Do not leave a deployment running indefinitely with outbox publishing disabled.

Properties: bootstrap servers = broker location; StringSerializer/Deserializer = raw text, manually decode JSON using Jackson 3; acks=all and enable.idempotence=true reduce producer retry duplicates within a session; max.in.flight=5 retains producer ordering under idempotence; request/delivery/max.block timeouts bound sends; auto-create=false prevents accidental topics; enable-auto-commit=false + ack-mode=record means commit after handler; auto-offset-reset=earliest only when group lacks valid offset; concurrency=1 default; retry-attempts=2, retry-backoff-ms=1000; publisher max-attempts=12, batch-size=20, interval-ms=1000. Acknowledgement from single broker is not high availability.

## 5. Runtime smoke and verification

Use a disposable CUSTOMER with empty cart and an active product with available stock owned by a disposable SELLER. No Postman. Authenticate interactively (JWTs never printed) or use S9_CUSTOMER_TOKEN/S9_SELLER_TOKEN temporarily.

```powershell
cd D:\Projects\lg-ecommerce-microservices
.\infrastructure\kafka\sprint9\smoke-test.ps1 -ProductId 1
```

Replace 1 with the dedicated test product. No concurrent activity on that stock. Script creates a disposable order, checks replay and cancellation, records order number, verifies stock and events and describes groups. If it fails after checkout, inspect the printed order number and use the existing cancellation flow for the disposable account; do not blindly create another order. Read-only SQL in MySQL Workbench, substitute actual order number:

```sql
SELECT event_type,status,attempts,published_at FROM lg_ecommerce_order.s9_outbox WHERE aggregate_id='ORDER_NUMBER';
SELECT consumer_name,event_type,outcome,source_partition,source_offset FROM lg_ecommerce_order.s9_processed_event WHERE correlation_id='ORDER_NUMBER' ORDER BY processed_at;
SELECT event_type,status,attempts FROM lg_ecommerce_inventory.s9_outbox WHERE payload LIKE '%ORDER_NUMBER%';
```

Expect notification-delivery / DELIVERED_LOCAL, no duplicate logical router receipt and PUBLISHED rows. Payment actual live provider capture is separately tracked; run fixture tests for LG-163; no fake production payment endpoint. For learning/DLT/restart use only the learning topic:
```powershell
cd D:\kafka
$nonce=[guid]::NewGuid().ToString()
"Learning Sprint 9 $nonce" | .\bin\windows\kafka-console-producer.bat --bootstrap-server 127.0.0.1:9092 --topic lg160-producer-test
"{broken-$nonce" | .\bin\windows\kafka-console-producer.bat --bootstrap-server 127.0.0.1:9092 --topic lg160-producer-test
.\bin\windows\kafka-console-consumer.bat --bootstrap-server 127.0.0.1:9092 --topic lg160-producer-test.DLT --from-beginning --timeout-ms 10000
.\bin\windows\kafka-consumer-groups.bat --bootstrap-server 127.0.0.1:9092 --describe --group lg161-learning-v1
```
Expect the malformed record on DLT, normal message has learning receipt. Stop Order Service, produce a new learning message, restart it using same group and compare offsets/lag and SQL receipts. Stop Kafka via Ctrl+C, restart using same config (never format), verify old learning records remain readable. Optional safe outage test: stop broker, create/cancel a disposable order, verify pending rows and stock invariants, restart broker before retry exhaustion and verify eventual publication and receipts. Do not use real payments. Record results rather than assume success.

## 6. Monitoring and troubleshooting

Existing actuator Prometheus endpoint remains. Inspect metrics `s9.outbox.published`, `s9.outbox.failure`, `s9.outbox.pending`, `s9.outbox.parked.rows`, `s9.outbox.delay`, `s9.consumer.processed`, `s9.consumer.duplicate`, `s9.consumer.failure`, `s9.consumer.retry.attempt`, `s9.consumer.deadletter`, `s9.consumer.duration` (Prometheus replaces dots with underscores, adds suffixes; inspect actual export). Group lag from CLI. Learning listener processing timing is not instrumented separately; business listeners are. IDs aren't labels.
- Kafka path errors: verify JAVA_HOME/bin/java.exe and D:\kafka\bin\windows scripts.
- No event: check outbox PENDING/PARKED, publisher flag, topic names, bootstrap, broker ack and logs; never regenerate IDs.
- No consumer: check flags, dev profile for learning, groups, lag, DLT. Do not reset production offsets casually.
- DLT: inspect original record and exception headers locally; fix fault and review; do not replay unverified payment/stock messages.
- PARKED: investigate and stop publisher first. Only after confirming broker/topic restored, requeue a specifically reviewed row (in its owning DB): `UPDATE s9_outbox SET status='PENDING',attempts=0,next_attempt_at=UTC_TIMESTAMP(6) WHERE id=<reviewed_id> AND status='PARKED';` Same eventId preserved. Restart publisher. No auto-deletion of outbox/receipts; define retention/archive before production.
- Single-node PLAINTEXT is development-only, no HA or broker authentication. Production requires TLS/SASL, ACLs, replication, retention/partition planning, alerting and a durable notification provider. No cross-topic order guarantee. Older events may be redelivered; order state is controlled by existing REST/business rules.

## 7. Git closure (only after successful checks)

```powershell
cd D:\Projects\lg-ecommerce-microservices
git status --short
git add order-service inventory-service payment-service infrastructure/kafka/sprint9
git diff --cached --check
git diff --cached --stat
git commit -m "feat(sprint-9): complete Kafka event-driven architecture (LG-161 to LG-166)"
git push -u origin feature/sprint-9-kafka-event-driven-architecture
```

PR base **develop**, compare feature/sprint-9-kafka-event-driven-architecture. Description:
- LG-161 consumer groups, dev learning consumer, persistent dedup and offsets.
- LG-162 transactionally persisted order facts.
- LG-163 verified payment events and safe audit, existing REST settlement preserved.
- LG-164 stock movement events, original stock locking/idempotency preserved.
- LG-165 independent notification routing and local delivery receipts.
- LG-166 outbox recovery, bounded consumer retry/DLT, metrics.
- Additive DB tables, config PR [link], no Sprint 10.
- Test evidence [paste real Maven totals, MySQL tests, runtime smoke result, broker restart/DLT evidence].
- Known limitations: local notification adapter, separate Razorpay sandbox, single-node broker.

After verified merge, `git switch develop; git pull --ff-only origin develop; git branch -d feature/sprint-9-kafka-event-driven-architecture`. Config repo after verified merge: `git switch main; git pull --ff-only origin main; git branch -d feature/sprint-9-kafka-config`. Delete remote feature branch only after merge confirmation. Do not merge develop into main as part of this task.

## Completion report checklist (not yet completed)

LG-159/160 previously completed per user evidence. LG-161–166 implementation delivered; compile/test/runtime data pending. Record all actual Maven counts; isolated DB checks; live checkout order ID and stock before/after; consumer groups and DLT; restart/outbox recovery; config PR and develop PR URLs/merge status. Mark sprint complete only after these pass. No Sprint 10 work.

## Exact source file manifest

```text
A	infrastructure/kafka/sprint9/README.md
A	infrastructure/kafka/sprint9/create-topics.ps1
A	infrastructure/kafka/sprint9/schema.sql
A	infrastructure/kafka/sprint9/smoke-test.ps1
M	inventory-service/pom.xml
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/EventEnvelope.java
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/OutboxEvent.java
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/OutboxJob.java
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/OutboxRepository.java
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/OutboxSchedulerConfig.java
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/OutboxSender.java
A	inventory-service/src/main/java/com/lg/ecommerce/inventory/events/OutboxWriter.java
M	inventory-service/src/main/java/com/lg/ecommerce/inventory/service/impl/InventoryTransactions.java
M	inventory-service/src/main/resources/application.properties
M	inventory-service/src/test/java/com/lg/ecommerce/inventory/integration/InventoryIntegrationTest.java
M	inventory-service/src/test/resources/application-test.properties
A	order-service/src/main/java/com/lg/ecommerce/order/events/BusinessEventListeners.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/ConsumerErrorConfig.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/EventDecoder.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/EventEnvelope.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/EventProcessor.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/InvalidEventException.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/LearningConsumer.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/OutboxEvent.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/OutboxJob.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/OutboxRepository.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/OutboxSchedulerConfig.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/OutboxSender.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/OutboxWriter.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/ProcessedEvent.java
A	order-service/src/main/java/com/lg/ecommerce/order/events/ProcessedEventRepository.java
M	order-service/src/main/java/com/lg/ecommerce/order/orchestration/OrderTransactions.java
M	order-service/src/main/resources/application.properties
M	order-service/src/test/java/com/lg/ecommerce/order/integration/AbstractOrderConcurrencyCases.java
A	order-service/src/test/java/com/lg/ecommerce/order/integration/Sprint9KafkaIntegrationTest.java
A	order-service/src/test/java/com/lg/ecommerce/order/integration/Sprint9OutboxRecoveryTest.java
M	order-service/src/test/resources/application-test.properties
M	payment-service/pom.xml
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/EventEnvelope.java
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/OutboxEvent.java
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/OutboxJob.java
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/OutboxRepository.java
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/OutboxSchedulerConfig.java
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/OutboxSender.java
A	payment-service/src/main/java/com/lg/ecommerce/payment/events/OutboxWriter.java
M	payment-service/src/main/java/com/lg/ecommerce/payment/service/PaymentTx.java
M	payment-service/src/main/java/com/lg/ecommerce/payment/service/PaymentWorker.java
M	payment-service/src/main/resources/application.properties
M	payment-service/src/test/java/com/lg/ecommerce/payment/integration/AbstractPaymentCases.java
M	payment-service/src/test/resources/application-test.properties
```
