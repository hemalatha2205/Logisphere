# LogiSphere — Architecture

## 1. Architectural Pattern

LogiSphere implements a **microservices architecture** combining:
- **Synchronous REST** via Spring Cloud Gateway (MVC) and `RestClient` / `RestTemplate` for immediate read/validation calls.
- **Asynchronous Event Choreography** via Apache Kafka (`order.created`, `shipment.status.updated`) for lifecycle synchronization.
- **Database-per-Service** isolation across 6 MySQL 8.0 schemas.
- **Client-side Service Discovery** with Netflix Eureka.

## 2. Container Topology (Docker Compose)

All 12 containers communicate on the bridge network `logisphere-net`:

- **Published to host:** `frontend` (`5173 → 8080`), `api-gateway` (`8080`), `eureka-server` (`8761`), `auth-service` (`8082`), `product-service` (`8083`), `inventory-service` (`8084`), `order-service` (`8085`), `shipment-service` (`8086`), `delivery-service` (`8087`).
- **Internal only:** `mysql-db` (`3306`, persisted on volume `logisphere_mysql_data`), `zookeeper` (`2181`), `kafka` (`9092`).

## 3. Inter-Service Communication Map

| Caller | Target | Mechanism | Auth | Purpose |
|---|---|---|---|---|
| `frontend` | `api-gateway` | HTTP/JSON (Axios) | `Authorization: Bearer <user-jwt>` | All portal API calls |
| `api-gateway` | All 6 services | Eureka `lb://SERVICE-NAME` | Forwarded headers | Path-based routing + CORS |
| `auth-service` | `delivery-service` | REST `POST /delivery-persons/provision` | `X-Internal-Service-Token` | Auto-create driver KYC profile |
| `product-service` | `auth-service` | REST `GET /auth/supplier/{id}` | Forwarded user JWT | Verify supplier is `APPROVED` |
| `inventory-service` | `product-service` | REST `GET /products/{id}` | Public catalog GET | Verify supplier owns product |
| `order-service` | `product-service` | REST `GET /products/{id}` | Public catalog GET | Authoritative price & enrichment |
| `order-service` | `product-service` | REST `GET /products/supplier/{id}` | Forwarded user JWT | Resolve supplier's product IDs |
| `order-service` | `inventory-service` | REST `GET /inventory/{id}`, `POST /remove`, `POST /add` | `X-Internal-Service-Token` | Check, atomically deduct & compensate stock |
| `order-service` | `shipment-service` | REST `POST /shipments` | `X-Internal-Service-Token` | Initialize shipment record |
| `order-service` | `shipment-service` | Kafka `order.created` | Internal broker | Async fallback shipment creation (idempotent if REST succeeded) |
| `shipment-service` | `delivery-service` | REST `GET /delivery-persons/user/{id}/assignments`, `POST /assignments/auto-assign` | `X-Internal-Service-Token` | Driver ownership check & auto-assign |
| `shipment-service` | `order-service`, `delivery-service` | Kafka `shipment.status.updated` | Internal broker | Sync order status (`PACKED`/`SHIPPED`/`DELIVERED`) & delivery assignment (`PICKED_UP`/`COMPLETED`) |

## 4. Shipment Lifecycle State Machine

Enforced in `ShipmentService.isValidNextStatus()`:

```text
CREATED -> PACKED -> SHIPPED -> IN_TRANSIT -> OUT_FOR_DELIVERY -> DELIVERED
```

Skipping states (e.g. `CREATED → DELIVERED`) or repeating terminal states (`DELIVERED → DELIVERED`) is rejected with `HTTP 400`.

## 5. Order-to-Delivery Sequence

```mermaid
sequenceDiagram
    participant C as Customer (React)
    participant GW as API Gateway
    participant O as order-service
    participant P as product-service
    participant I as inventory-service
    participant S as shipment-service
    participant K as Kafka
    participant D as delivery-service

    C->>GW: POST /orders (Bearer JWT + Idempotency-Key)
    GW->>O: Forward /orders
    O->>P: GET /products/{id} (authoritative price)
    O->>I: GET /inventory/{id} (pre-check)
    O->>I: POST /inventory/{id}/remove (X-Internal-Service-Token, atomic)
    O->>O: Save Order + OrderItems (compensates stock on failure)
    O->>S: POST /shipments (X-Internal-Service-Token)
    O->>K: Publish order.created (Jackson JSON)
    K-->>S: Consume order.created (idempotent ignore if exists)
    D->>GW: Assigned driver PUT /shipments/{id}/status
    GW->>S: Forward status update
    S->>D: GET /delivery-persons/user/{id}/assignments (X-Internal-Service-Token)
    S->>K: Publish shipment.status.updated
    K-->>O: Sync Order status (PACKED / SHIPPED / DELIVERED)
    K-->>D: Complete DeliveryAssignment on DELIVERED
```
