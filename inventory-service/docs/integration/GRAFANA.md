# Inventory monitoring
When Prometheus has scraped Inventory Service, create a Grafana dashboard with these queries:
- Operations per minute: sum by (operation) (rate(inventory_operations_total[5m])) * 60
- Failed reservations: rate(inventory_reservations_failed_total[5m])
- Insufficient stock: rate(inventory_insufficient_stock_total[5m])
- Idempotency replays: rate(inventory_idempotency_replays_total[5m])
- Concurrency conflicts: rate(inventory_concurrency_conflicts_total[5m])
- Required dependency failures: sum by (service) (rate(inventory_downstream_failures_total[5m]))
- Cleanup mean duration: rate(inventory_reservation_cleanup_duration_seconds_sum[5m]) / rate(inventory_reservation_cleanup_duration_seconds_count[5m])
Counters are registered when first used. Verify /actuator/prometheus locally and target UP in Prometheus.
No existing Prometheus or Grafana configuration was found in the supplied repository ZIP; merge the provided job into your local monitoring setup.
