# LogiSphere

A cloud-native logistics and supply chain management platform built with **React 19 + Vite**, **8 Java 21 / Spring Boot 4.1.1 microservices**, **MySQL 8.0** (6 isolated schemas), **Apache Kafka**, **Netflix Eureka**, **Spring Cloud API Gateway (MVC)**, and **Docker Compose**.

Supports four role-based portals: **Customer**, **Supplier**, **Delivery Partner**, and **Admin**.

---

## Architecture

```mermaid
flowchart TD
    UI["React 19 + Vite SPA (:5173)"]
    GW["api-gateway (:8080)"]
    EU["eureka-server (:8761)"]

    AUTH["auth-service (:8082)"]
    PROD["product-service (:8083)"]
    INV["inventory-service (:8084)"]
    ORD["order-service (:8085)"]
    SHIP["shipment-service (:8086)"]
    DEL["delivery-service (:8087)"]

    KAFKA["Kafka (:9092) + ZooKeeper (:2181)"]
    DB[("MySQL 8.0 (6 Schemas)")]

    UI -->|"HTTP + Bearer JWT"| GW
    GW <--> EU
    GW -->|"/auth/**"| AUTH
    GW -->|"/products/**"| PROD
    GW -->|"/inventory/**"| INV
    GW -->|"/orders/**"| ORD
    GW -->|"/shipments/**"| SHIP
    GW -->|"/assignments/**, /delivery-persons/**"| DEL

    ORD -->|"order.created"| KAFKA
    KAFKA --> SHIP
    SHIP -->|"shipment.status.updated"| KAFKA
    KAFKA --> ORD
    KAFKA --> DEL

    AUTH --- DB
    PROD --- DB
    INV --- DB
    ORD --- DB
    SHIP --- DB
    DEL --- DB
```

| Service | Port | Database | Purpose |
|---|---:|---|---|
| `eureka-server` | `8761` | — | Service registration & discovery |
| `api-gateway` | `8080` | — | Single entry point, routing & CORS |
| `auth-service` | `8082` | `logisphere_auth_db` | Auth, BCrypt, JWT, RBAC, supplier approval |
| `product-service` | `8083` | `logisphere_product_db` | Product catalog, search & filtering |
| `inventory-service` | `8084` | `logisphere_inventory_db` | Atomic stock deduction & restocking |
| `order-service` | `8085` | `logisphere_order_db` | Authoritative pricing, compensation, idempotency |
| `shipment-service` | `8086` | `logisphere_shipment_db` | Tracking & sequential status state machine |
| `delivery-service` | `8087` | `logisphere_delivery_db` | KYC audit trail, manual & auto assignment |

---

## Quick Start (Docker Compose)

**Prerequisites:** Docker Desktop.

```powershell
cd D:\LogiSphere\LogiSphere
copy .env.example .env
# Set a strong random JWT_SECRET (32+ chars) and DB password in .env

# Start all 12 containers (preserves existing database volume)
docker compose up -d

# Rebuild after code changes
docker compose up -d --build

# Check container status
docker compose ps

# Stop safely (do NOT pass -v unless you intend to erase DB data)
docker compose stop
```

### Local URLs

| Component | URL |
|---|---|
| Frontend | `http://localhost:5173` |
| API Gateway | `http://localhost:8080` |
| Eureka Dashboard | `http://localhost:8761` |
| Actuator Health (any service) | `http://localhost:<port>/actuator/health` |

*(MySQL `3306`, ZooKeeper `2181`, and Kafka `9092` run internally on `logisphere-net`.)*

---

## Running Tests

```powershell
# Backend unit & security tests
cd LogiSphere\backend\auth-service; mvn -B test -Dtest=AuthServiceDeliveryTest
cd LogiSphere\backend\product-service; mvn -B test -Dtest=ProductDeleteSecurityTest
cd LogiSphere\backend\inventory-service; mvn -B test -Dtest=InventorySecurityTest
cd LogiSphere\backend\order-service; mvn -B test -Dtest=OrderServiceSecurityAndReliabilityTest
cd LogiSphere\backend\shipment-service; mvn -B test -Dtest=OrderCreatedListenerTest
cd LogiSphere\backend\delivery-service; mvn -B test "-Dtest=ShipmentStatusListenerTest,DeliveryAssignmentServiceTest,DeliveryPersonServiceTest"

# Frontend production build
cd LogiSphere\frontend; npm run build
```

---

## Repository Structure

```text
.
├── README.md                  # Quick start & overview
├── render.yaml                # Render free-tier Blueprint (auth-service demo)
├── docs/                      # Technical documentation
│   ├── ARCHITECTURE.md
│   ├── API_DOCUMENTATION.md
│   ├── DATABASE_DESIGN.md
│   ├── SECURITY.md
│   ├── TESTING.md
│   └── DEPLOYMENT.md
└── LogiSphere/
    ├── .env.example           # Environment template (never commit .env)
    ├── docker-compose.yml     # 12-container local stack
    ├── init.sql               # Creates the 6 MySQL databases
    ├── monitoring/            # Optional K8s/Prometheus/Grafana Helm values & dashboards
    ├── frontend/              # React 19 + Vite SPA (Dockerfile, nginx.conf, vercel.json)
    └── backend/               # 8 Spring Boot microservices
```

---

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [API Documentation](docs/API_DOCUMENTATION.md)
- [Database Design](docs/DATABASE_DESIGN.md)
- [Security & RBAC](docs/SECURITY.md)
- [Testing Report](docs/TESTING.md)
- [Deployment Guide](docs/DEPLOYMENT.md)
