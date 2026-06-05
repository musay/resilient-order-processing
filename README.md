# Resillient Order Processing Microservices
### Spring Boot 3 - Java 21 - Resilience4j - Transactional Outbox - Saga Pattern

A production-quality example of migrating a monolithic Order Processing module into microservices, solving the **partial failure consistency problem** without distributed transactions (2PC).

---

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                      order-service :8080                    │
│                                                             │
│  POST /orders -> OrderService -> OrderSaga                  │
│                                       │                     │
│                         ┌─────────────┴──────────────┐      │
│                                                             │
│                InventoryClient               PaymentClient  │
│                [CircuitBreaker]              [CircuitBreaker│
│                     │                        + SlowCall]    │
│                     │                            │          │
│         ┌───────────┘                ┌───────────┘          │
│                                                             │
│  inventory-service:8081     payment-gateway-stub:8082       │
│                                                             │
│  [orders DB + outbox_events table]                          │
│  OutboxPublisher (scheduled) -> polls & publishes events    │
└─────────────────────────────────────────────────────────────┘
```

## Patterns Implemented

| Pattern | Where | Why |
|---------|-------|-----|
| **Saga (Orchestration)** | `OrderSaga` | Multi-step workflow with compensating transactions instead of 2PC |
| **Transactional Outbox** | `OutboxEvent` + `OutboxPublisher` | At-least-once event delivery without distributed TX |
| **Circuit Breaker** | `InventoryClient`, `PaymentClient` | Prevent cascading failures; fast-fail when downstream degrades |
| **Idempotency Keys** | All downstream calls | Safe retries without double-charging or double-reserving |

## Java 21 Features

| Feature | Usage |
|---------|-------|
| **Virtual Threads** | `spring.threads.virtual.enabled=true` — no thread-pool starvation under I/O-heavy saga steps |
| **Sealed Classes** | `SagaResult` — compile-time exhaustive pattern matching |
| **Records** | All DTOs + `OrderItem` |
| **Pattern Matching Switch** | `OrderController` — exhaustive `SagaResult` handling |
| **Text Blocks** | JPQL queries in repositories |

---

## Quick Start

### Prerequisites
- Java 21+
- Maven 3.9+
- Docker + Docker Compose (for full stack)

### Run Tests Only (no Docker needed)

```bash
cd order-processing
mvn clean test
```

### Run Full Stack Locally

```bash
# Happy path (all services healthy)
docker compose up

# Place an order
curl -s -X POST http://localhost:8080/orders \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "customer-42",
    "items": [
      { "productId": "prod-1", "productName": "Widget Pro", "quantity": 2, "unitPrice": 49.99 }
    ]
  }' | jq .

# Check order status
curl -s http://localhost:8080/orders/{orderId} | jq .
```

### Chaos Engineering Scenarios

#### 1. Payment Gateway Slow -> Circuit Breaker Opens
```bash
# Restart payment stub with 2.5s latency (above the 2s slow-call threshold)
APP_PAYMENT_LATENCY_MS=2500 docker compose up payment-gateway-stub

# Send 5+ orders — watch CB open in order-service logs:
# "CircuitBreaker 'payment-gateway' changed state from CLOSED to OPEN"
for i in {1..7}; do curl -s -X POST http://localhost:8080/orders -H "Content-Type: application/json" -d '{"customerId":"c1","items":[{"productId":"p1","productName":"Item","quantity":1,"unitPrice":10.00}]}'; done
```

#### 2. Inventory Service Down -> Saga Fails Fast (no compensation needed)
```bash
docker compose stop inventory-service

curl -s -X POST http://localhost:8080/orders \
  -H "Content-Type: application/json" \
  -d '{"customerId":"c1","items":[{"productId":"p1","productName":"Item","quantity":1,"unitPrice":10.00}]}' | jq .
# -> 503 with failureStage: "INVENTORY_RESERVATION", compensated: false
```

#### 3. Payment Fails After Inventory Reserved -> Compensation Runs
```bash
# 80% payment failure rate
APP_PAYMENT_FAILURE_RATE=0.8 docker compose up payment-gateway-stub

curl -s -X POST http://localhost:8080/orders \
  -H "Content-Type: application/json" \
  -d '{"customerId":"c1","items":[{"productId":"p1","productName":"Item","quantity":1,"unitPrice":10.00}]}' | jq .
# → 503 with failureStage: "PAYMENT_PROCESSING", compensated: true
# Look for: "[Saga] Compensating — releasing reservationId=..." in logs
```

### Observe the Circuit Breaker State

```bash
curl -s http://localhost:8080/actuator/circuitbreakers | jq .
curl -s http://localhost:8080/actuator/health | jq .components.circuitBreakers
```

---

## Project Structure

```
order-processing/
├── order-service/           # saga orchestrator, aggregate, outbox
├── inventory-service/       # reserve/release inventory
├── payment-gateway-stub/    # charge/refund with chaos params
└── docker-compose.yml       # Full stack orchestration
```

## Saga State Machine

```
PENDING
[Step 1] inventoryClient.reserve()
INVENTORY_RESERVED
[Step 2] paymentClient.charge()
CONFIRMED <- success path

PENDING / INVENTORY_RESERVED
failure detected
COMPENSATING <- releasing inventory (if reserved)
FAILED
```

## Production Hardening Notes

The following would be added in a real production deployment:

1. **Debezium CDC**: instead of polling-based `OutboxPublisher`
2. **Idempotency table**: in Order Service, deduplicate incoming `POST /orders` requests
3. **Saga persistence**:store saga state in DB for crash recovery mid-flight
4. **Retry queues**: async retry for failed compensation steps (separate from the main flow)
5. **Distributed tracing**: Micrometer tracing for cross-service trace correlation
6. **mTLS** between services: zero-trust networking
7. **Database per service**: inventory and payment get their own schemas when they graduate from stubs
