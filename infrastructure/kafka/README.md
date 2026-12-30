# Apache Kafka Setup — LG-159

## Overview

Apache Kafka provides the event-streaming infrastructure
for asynchronous communication between LG E-Commerce
microservices.

## Technology Stack

- Apache Kafka 4.4.0
- Java 17
- KRaft Mode
- Windows 11
- Single-node local development broker

## Configuration

- Broker Port: 9092
- Controller Port: 9093
- Installation Directory: D:/kafka
- Storage Directory: D:/kafka-data/lg159
- Node ID: 1
- Default Partitions: 1
- Replication Factor: 1
- Message Retention: 168 hours
- Automatic Topic Creation: Disabled

## First-Time Storage Initialization

Run from D:/kafka in PowerShell:

```powershell
$config = "D:\Projects\lg-ecommerce-microservices\infrastructure\kafka\server.properties"

$clusterId = (.\bin\windows\kafka-storage.bat random-uuid).Trim()

.\bin\windows\kafka-storage.bat format --standalone -t $clusterId -c $config
```

Initialize storage only once.

## Start Kafka

```powershell
cd D:\kafka

$config = "D:\Projects\lg-ecommerce-microservices\infrastructure\kafka\server.properties"

.\bin\windows\kafka-server-start.bat $config
```

## Stop Kafka

Press Ctrl+C in the broker terminal.

Do not format Kafka storage during restart.

## Verify Kafka

```powershell
.\bin\windows\kafka-topics.bat --list --bootstrap-server 127.0.0.1:9092
```

## Test Topic

- Topic: lg159-setup-test
- Partitions: 1
- Replication Factor: 1

## Testing Completed

- Kafka broker startup
- KRaft initialization
- Topic creation
- Producer and consumer communication
- Consumer group verification
- Offset and lag verification
- Message persistence after broker restart

## Limitations

This configuration is intended for local development.
It does not provide production-level security,
replication or high availability.

## Scope

LG-159 introduces Kafka infrastructure only.
Spring Kafka integration will be implemented in
subsequent tasks.

## LG-160 — Spring Kafka Producer

The Order Service contains a learning Kafka producer
using Spring Boot auto-configuration and KafkaTemplate.

### Dependencies

- spring-boot-starter-kafka
- spring-kafka-test (test scope)

### Topic

- Name: lg160-producer-test
- Partitions: 3
- Replication factor: 1

Create the topic manually:

```powershell
.\bin\windows\kafka-topics.bat --bootstrap-server 127.0.0.1:9092 --create --if-not-exists --topic lg160-producer-test --partitions 3 --replication-factor 1
```

### Producer configuration

- String key and value serializers
- acks=all
- Producer idempotence enabled
- Delivery timeout: 15000 ms
- Request timeout: 5000 ms
- Maximum blocking time: 5000 ms
- Linger: 5 ms
- Batch size: 16384 bytes

### Development APIs

POST /api/orders/dev/kafka/publish

POST /api/orders/dev/kafka/publish-json

These endpoints require the dev profile, explicit
activation, an authorized customer account and a
local connection.

They are blocked at API Gateway and disabled by default.

### Testing

```powershell
mvn -f order-service/pom.xml clean test
mvn -f api-gateway/pom.xml clean test
```

### Limitations

- Local single-broker infrastructure only.
- No production event publishing.
- No production Kafka consumers.
- Producer idempotence is not business-level
  exactly-once processing.
- An HTTP timeout does not prove that a record
  was never appended.
- Existing checkout and payment business operations
  do not depend on Kafka.