# LogiSphere — Cloud-Native Logistics & Supply Chain Platform

LogiSphere is a microservices-based logistics and supply chain management platform built with **React 19 + Vite**, **Java 21 + Spring Boot 4.1.1**, **MySQL 8.0**, **Apache Kafka**, **Netflix Eureka**, **Spring Cloud API Gateway (MVC)**, and **Docker Compose**.

It connects four user roles — **Customer**, **Supplier**, **Delivery Partner**, and **Admin** — across authentication, product cataloging, inventory tracking, order placement, shipment lifecycle tracking, delivery partner KYC governance, and dispatch management.

---

## Table of Contents

1. [Problem Statement & Objectives](#1-problem-statement--objectives)
2. [Key Features](#2-key-features)
3. [Technology Stack](#3-technology-stack)
4. [Microservices Architecture](#4-microservices-architecture)
5. [Folder Structure](#5-folder-structure)
6. [The 8 Microservices](#6-the-8-microservices)
7. [Database-per-Service Design](#7-database-per-service-design)
8. [API Gateway & Service Discovery](#8-api-gateway--service-discovery)
9. [JWT Authentication & RBAC](#9-jwt-authentication--rbac)
10. [Kafka Event-Driven Architecture](#10-kafka-event-driven-architecture)
11. [Role Workflows](#11-role-workflows)
12. [Local Setup & Environment Variables](#12-local-setup--environment-variables)
13. [Running with Docker Compose](#13-running-with-docker-compose)
14. [Service URLs](#14-service-urls)
15. [API Testing & Verification](#15-api-testing--verification)
16. [Troubleshooting](#16-troubleshooting)
17. [Verified Test Results](#17-verified-test-results)
18. [Documentation Index](#18-documentation-index)
19. [Future Improvements](#19-future-improvements)

---

## 1. Problem Statement & Objectives

**Problem:** Traditional monolithic logistics apps tightly couple catalog, inventory, ordering, shipping, and delivery management inside one codebase and database, making them harder to isolate, secure, evolve, and scale independently.

**Objectives:**
- Decompose core logistics domains into independent Spring Boot microservices with isolated MySQL databases.
- Secure all user and service-to-service boundaries with stateless JWT authentication, RBAC, ownership validation, and signed internal service tokens.
- Keep order, shipment, and delivery lifecycles synchronized via Apache Kafka events.
- Prevent overselling, client-side price tampering, and duplicate order submission.
- Containerize the full stack with Docker Compose for reproducible local execution.

---

## 2. Key Features

- **Multi-Role Portals:** Dedicated React dashboards for `CUSTOMER`, `SUPPLIER`, `DELIVERY_PERSON`, and `ADMIN`.
- **Service Discovery & Gateway:** Single API entry point (`:8080`) routing dynamically via Eureka (`:8761`).
- **Hardened Auth & Security:** BCrypt password hashing (`$2a$10$`), strong password policy (12+ chars, upper/lower/number/symbol), stateless `HS256` JWTs, role & ownership checks, blocked `ADMIN` self-registration, and separate `X-Internal-Service-Token` for inter-service calls.
- **Reliable Order Processing:** Atomic conditional stock deduction, authoritative server-side price lookup from `product-service`, automatic stock rollback compensation on failure, and `Idempotency-Key` duplicate prevention.
- **KYC & Audit Trail:** Delivery partner KYC submission, admin review decisions (`APPROVED`, `REJECTED`, `ADDITIONAL_INFORMATION_REQUIRED`, `SUSPENDED`), resubmission, and audit log history.
- **Shipment State Machine & Kafka Sync:** Enforced sequential transitions (`CREATED → PACKED → SHIPPED → IN_TRANSIT → OUT_FOR_DELIVERY → DELIVERED`) propagated via Kafka to `order-service` and `delivery-service`.
- **Observability Ready:** Spring Boot Actuator (`/actuator/health`, `/actuator/info`, `/actuator/prometheus`) exposed on all 8 services, with optional Prometheus/Grafana Helm configs in `LogiSphere/monitoring/`.

---

## 3. Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React 19, Vite 8, React Router 7, Axios, Lucide Icons |
| Backend | Java 21, Spring Boot 4.1.1, Spring Cloud Gateway (MVC), Spring Data JPA, Spring Security |
| Discovery | Netflix Eureka Server & Client |
| Databases | MySQL 8.0 (6 schemas); H2 (in-memory MySQL mode) configured for Render free-tier auth demo |
| Messaging | Apache Kafka (`confluentinc/cp-kafka:7.4.4`) & ZooKeeper (`cp-zookeeper:7.4.4`) |
| Security | `jjwt` 0.12.6 (`HS256`), BCrypt, RBAC, separate `X-Internal-Service-Token` |
| Containers & CI | Docker multi-stage builds, Docker Compose, Nginx (unprivileged), GitLab CI/CD |
| Monitoring (optional) | Spring Boot Actuator, Micrometer Prometheus, Helm values & 4 Grafana dashboards |

---

## 4. Microservices Architecture

```mermaid
flowchart TD
    UI["React 19 + Vite SPA (Port 5173)"]
    GW["api-gateway (Port 8080)"]
    EU["eureka-server (Port 8761)"]

    AUTH["auth-service (8082)"]
    PROD["product-service (8083)"]
    INV["inventory-service (8084)"]
    ORD["order-service (8085)"]
    SHIP["shipment-service (8086)"]
    DEL["delivery-service (8087)"]

    KAFKA["Apache Kafka (9092) + ZooKeeper (2181)"]
    DB[("MySQL 8.0 (6 Isolated Schemas)")]

    UI -->|"HTTP + Bearer JWT"| GW
    GW <--> EU
    GW -->|"/auth/**"| AUTH
    GW -->|"/products/**"| PROD
    GW -->|"/inventory/**"| INV
    GW -->|"/orders/**"| ORD
    GW -->|"/shipments/**"| SHIP
    GW -->|"/assignments/**, /delivery-persons/**"| DEL

    AUTH -.->|"REST + Internal Token: provision KYC"| DEL
    PROD -.->|"REST + Bearer JWT: verify supplier"| AUTH
    INV -.->|"REST: product ownership lookup"| PROD
    ORD -.->|"REST + Internal Token: stock/add/remove"| INV
    ORD -.->|"REST: authoritative price lookup"| PROD
    ORD -.->|"REST + Internal Token: create shipment"| SHIP
    SHIP -.->|"REST + Internal Token: driver check/assign"| DEL

    ORD -->|"publish: order.created"| KAFKA
    KAFKA -->|"consume: order.created"| SHIP
    SHIP -->|"publish: shipment.status.updated"| KAFKA
    KAFKA -->|"consume: shipment.status.updated"| ORD
    KAFKA -->|"consume: shipment.status.updated"| DEL

    AUTH --- DB
    PROD --- DB
    INV --- DB
    ORD --- DB
    SHIP --- DB
    DEL --- DB
```

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for deeper design details.

---

## 5. Folder Structure

```text
D:\LogiSphere\
├── README.md                          # Root project guide
├── render.yaml                        # Render free-tier Blueprint (auth-service)
├── .gitignore                         # Root ignore rules (secrets, target, node_modules, dist)
├── LOGISPHERE_PROJECT_GUIDE.txt       # Notepad-ready viva/demo cheat sheet
├── docs/                              # Technical documentation
│   ├── ARCHITECTURE.md
│   ├── API_DOCUMENTATION.md
│   ├── DATABASE_DESIGN.md
│   ├── SECURITY.md
│   ├── TESTING.md
│   ├── DEPLOYMENT.md
│   └── PORTFOLIO_AND_INTERVIEW.md
├── Project-Reports/                   # College review PDFs/PPTX/notes
└── LogiSphere/                        # Main application root
    ├── .env.example                   # Environment variable template (never commit .env)
    ├── .gitlab-ci.yml                 # GitLab CI/CD pipeline
    ├── docker-compose.yml             # 12-container local stack orchestration
    ├── init.sql                       # Creates the 6 MySQL databases
    ├── monitoring/                    # Optional K8s/Prometheus/Grafana values & dashboards
    ├── frontend/                      # React 19 + Vite SPA (Dockerfile, nginx.conf, vercel.json)
    └── backend/                       # 8 Spring Boot microservices
        ├── eureka-server/
        ├── api-gateway/
        ├── auth-service/
        ├── product-service/
        ├── inventory-service/
        ├── order-service/
        ├── shipment-service/
        └── delivery-service/
```

---

## 6. The 8 Microservices

| Service | Port | Database | Responsibility |
|---|---:|---|---|
| `eureka-server` | `8761` | — | Service registration & discovery |
| `api-gateway` | `8080` | — | Single entry point, path routing, single CORS layer in Docker Compose |
| `auth-service` | `8082` | `logisphere_auth_db` | Registration, login, JWT issuance, profiles, password change, supplier approval |
| `product-service` | `8083` | `logisphere_product_db` | Product catalog CRUD (`POST`, `PUT`, `GET`), search, category & supplier queries |
| `inventory-service` | `8084` | `logisphere_inventory_db` | Stock records, atomic conditional decrement, restocking |
| `order-service` | `8085` | `logisphere_order_db` | Authoritative-price checkout, stock compensation, idempotency, order history |
| `shipment-service` | `8086` | `logisphere_shipment_db` | Shipment creation, tracking number generation, sequential state machine |
| `delivery-service` | `8087` | `logisphere_delivery_db` | Delivery KYC profiles, audit logs, manual/auto assignment, workload tracking |

---

## 7. Database-per-Service Design

Each business service owns an isolated MySQL 8.0 schema created by [`LogiSphere/init.sql`](LogiSphere/init.sql):
- `logisphere_auth_db` (`users`, `supplier_profiles`)
- `logisphere_product_db` (`products`, `product_images`)
- `logisphere_inventory_db` (`inventory`)
- `logisphere_order_db` (`orders`, `order_items`)
- `logisphere_shipment_db` (`shipments`)
- `logisphere_delivery_db` (`delivery_persons`, `delivery_assignments`, `delivery_kyc_audit_logs`)

Services never directly query another service's database. Full table breakdown: [docs/DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md).

---

## 8. API Gateway & Service Discovery

- **Eureka Server (`8761`)** maintains the live registry of all 7 client services (`API-GATEWAY`, `AUTH-SERVICE`, `PRODUCT-SERVICE`, `INVENTORY-SERVICE`, `ORDER-SERVICE`, `SHIPMENT-SERVICE`, `DELIVERY-SERVICE`).
- **API Gateway (`8080`)** routes requests using `lb://<SERVICE-NAME>` by default (or direct URLs via env vars like `AUTH_SERVICE_URL`), and owns CORS (`http://localhost:*`, `https://*.vercel.app`, `https://*.onrender.com`).

---

## 9. JWT Authentication & RBAC

- **User Auth:** `auth-service` hashes passwords with BCrypt and returns a signed `HS256` JWT carrying `userId`, `sub` (email), and `role` (`CUSTOMER`, `SUPPLIER`, `DELIVERY_PERSON`, `ADMIN`).
- **Privilege Escalation Prevention:** Public `POST /auth/register` rejects `role: "ADMIN"` with `HTTP 400`.
- **Internal Service Auth:** Inter-service calls use a dedicated `X-Internal-Service-Token` header (`typ="internal"`, `role="SERVICE"`, 5-min TTL) signed with `JWT_SECRET`. Internal tokens are rejected as user JWTs, and user JWTs are rejected as internal tokens.
- Full RBAC matrix & security audit: [docs/SECURITY.md](docs/SECURITY.md).

---

## 10. Kafka Event-Driven Architecture

| Topic | Producer | Consumer Group(s) | Behavior |
|---|---|---|---|
| `order.created` | `order-service` (serialized via Jackson `ObjectMapper`) | `shipment-service-group` | Consumes event and checks `findByOrderId` (idempotent log-only since shipment is created via synchronous REST from `order-service`) |
| `shipment.status.updated` | `shipment-service` | `order-service-group`, `delivery-service-group` | `order-service` syncs order status (`PACKED` / `SHIPPED` / `DELIVERED`); `delivery-service` marks assignment `COMPLETED` when status is `DELIVERED` |

---

## 11. Role Workflows

- **Customer (`/customer`):** Register/login → browse/search catalog (case-insensitive categories) → cart → checkout (with `Idempotency-Key` & authoritative server pricing) → order history → 6-stage shipment tracking.
- **Supplier (`/supplier`):** Register store → wait for Admin approval (`403` until `APPROVED`) → add/edit products → create/restock inventory → view supplier orders.
- **Delivery Partner (`/delivery`):** Register with KYC → `auth-service` provisions profile via internal token → track verification status / resubmit if requested → view assigned & completed deliveries → advance shipment status sequentially.
- **Admin (`/admin`):** Manage users, verify suppliers, review delivery KYC with mandatory notes & immutable audit trail, view global catalog/inventory/orders, manually or auto-assign shipments, view operational alerts and analytics.

---

## 12. Local Setup & Environment Variables

**Prerequisites:** Docker Desktop, (optional for direct local dev: Java 21, Maven 3.9+, Node.js 22+, npm 10+).

```powershell
cd D:\LogiSphere\LogiSphere
copy .env.example .env
# Edit .env to set strong JWT_SECRET (32+ chars) and local DB password
```

Required variables are documented in [`LogiSphere/.env.example`](LogiSphere/.env.example) and [`LogiSphere/frontend/.env.example`](LogiSphere/frontend/.env.example).

---

## 13. Running with Docker Compose

```powershell
cd D:\LogiSphere\LogiSphere

# Start all 12 containers (preserves existing MySQL volume)
docker compose up -d

# Rebuild after code changes (without wiping database)
docker compose up -d --build

# Inspect status
docker compose ps

# Stop safely (NEVER run docker compose down -v unless you intend to wipe data)
docker compose stop
```

---

## 14. Service URLs

| Component | Local URL |
|---|---|
| Frontend | `http://localhost:5173` |
| API Gateway | `http://localhost:8080` |
| Eureka Dashboard | `http://localhost:8761` |
| Auth Service | `http://localhost:8082` |
| Product Service | `http://localhost:8083` |
| Inventory Service | `http://localhost:8084` |
| Order Service | `http://localhost:8085` |
| Shipment Service | `http://localhost:8086` |
| Delivery Service | `http://localhost:8087` |

*(MySQL `3306`, ZooKeeper `2181`, and Kafka `9092` run internally on `logisphere-net`.)*

---

## 15. API Testing & Verification

Full endpoint reference and sample `curl`/PowerShell checks: [docs/API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md).

Run automated unit & security tests locally:
```powershell
cd D:\LogiSphere\LogiSphere\backend\auth-service; mvn -B test -Dtest=AuthServiceDeliveryTest
cd D:\LogiSphere\LogiSphere\backend\delivery-service; mvn -B test "-Dtest=ShipmentStatusListenerTest,DeliveryAssignmentServiceTest,DeliveryPersonServiceTest"
cd D:\LogiSphere\LogiSphere\backend\order-service; mvn -B test -Dtest=OrderServiceSecurityAndReliabilityTest
cd D:\LogiSphere\LogiSphere\backend\inventory-service; mvn -B test -Dtest=InventorySecurityTest
```

---

## 16. Troubleshooting

- **Kafka exits with `NodeExistsException` on restart:** ZooKeeper briefly holds a stale ephemeral broker session from the prior shutdown (expires in ~18s). Wait ~20s and run `docker compose up -d` again.
- **`503 Unable to find instance for <SERVICE>` after rebuilding one container:** `api-gateway` caches the Eureka registry for ~30s. Wait 30s or run `docker restart logisphere-gateway`.
- **Browser login fails with CORS multiple header values:** Ensure `AUTH_CORS_ENABLED=false` is set on `auth-service` in `docker-compose.yml` so only `api-gateway` sets `Access-Control-Allow-Origin`.
- **Stale UI changes in browser:** Hard reload (`Ctrl+Shift+R`) after rebuilding `frontend`.

---

## 17. Verified Test Results

- **Backend Unit & Security Tests:** `32 / 32 PASS` (`auth-service`: 8, `delivery-service`: 16, `order-service`: 4, `inventory-service`: 4).
- **Live Negative Security Matrix:** `21 / 21 PASS` (all unauthorized/cross-user/forged-token requests blocked with `400`/`401`/`403`).
- **Actuator Health & Prometheus:** `8 / 8 UP` (`prometheus=200`).
- **Eureka Registry:** `7 / 7 UP`.
- **Kafka Consumer Groups:** `3 / 3` active with `LAG = 0`.
- **Browser E2E (4 Portals at `1280×800`):** `PASS` — 0 JS console errors, 0 API 4xx/5xx responses.
- **Full breakdown:** [docs/TESTING.md](docs/TESTING.md).

---

## 18. Documentation Index

- [Architecture Guide](docs/ARCHITECTURE.md)
- [API Documentation](docs/API_DOCUMENTATION.md)
- [Database Design](docs/DATABASE_DESIGN.md)
- [Security & RBAC](docs/SECURITY.md)
- [Testing Report](docs/TESTING.md)
- [Deployment Guide (Local, Vercel, Render)](docs/DEPLOYMENT.md)
- [Portfolio, Resume & Interview Guide](docs/PORTFOLIO_AND_INTERVIEW.md)

---

## 19. Future Improvements

- Add `DELETE /products/{id}` with RBAC and soft-delete protection.
- Move `order-service` idempotency keys from bounded in-memory cache to Redis or a unique DB table for horizontal scaling.
- Make `shipment-service`'s `OrderCreatedListener` create shipments asynchronously on REST fallback with dead-letter topic (DLT) handling.
- Add product-service `SecurityConfig` internal-service verification and remove the fallback dev secret from `auth-service/application.properties`.
- Deploy full microservices stack on a managed Kubernetes cluster or container platform supporting MySQL + Kafka.
- Resolve remaining pre-existing ESLint warnings in untouched frontend pages.
