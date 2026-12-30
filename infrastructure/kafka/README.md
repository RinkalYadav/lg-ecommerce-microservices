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