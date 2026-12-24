# LogiSphere — Portfolio, Resume & Interview Guide

## 1. Concise Portfolio Overview

**LogiSphere** is a cloud-native logistics and supply chain management platform built with **React 19, Java 21, Spring Boot, MySQL 8, Apache Kafka, Eureka, Spring Cloud Gateway, and Docker Compose**. Across 8 microservices and 4 role-based portals (Customer, Supplier, Delivery Partner, Admin), it manages end-to-end authentication, cataloging, inventory, order checkout, shipment tracking, and delivery KYC/dispatch.

## 2. GitHub Repository Description

> Cloud-native logistics & supply chain platform built with React 19 + 8 Spring Boot 4 microservices, MySQL database-per-service, Apache Kafka event choreography, Netflix Eureka, Spring Cloud Gateway, JWT/RBAC + internal service tokens, and Docker Compose.

## 3. Resume-Ready Bullet Points

- Architected **LogiSphere**, a microservices logistics platform (**8 Java 21 / Spring Boot services**, **React 19 + Vite**, **6 isolated MySQL schemas**, **Docker Compose**) supporting Customer, Supplier, Delivery Partner, and Admin portals.
- Hardened authentication & authorization using **BCrypt**, stateless **HS256 JWTs**, **RBAC**, ownership checks, and separate short-lived **`X-Internal-Service-Token`** headers for inter-service calls — verified with **21/21 passing live negative security tests** and **32/32 backend unit/security tests**.
- Built reliable order checkout with **atomic conditional stock decrement**, **authoritative server-side price validation**, **automatic stock rollback compensation**, and **`Idempotency-Key` deduplication** to prevent overselling, price tampering, and duplicate charges.
- Integrated **Apache Kafka** (`order.created`, `shipment.status.updated`) to synchronize order statuses and delivery assignments asynchronously with zero consumer lag across 3 consumer groups.

## 4. Key Engineering Challenges & Solutions

| Challenge | Solution |
|---|---|
| Unauthenticated internal REST endpoints risking external abuse | Introduced a separate signed `X-Internal-Service-Token` (`typ=internal`, `role=SERVICE`, 5-min TTL) rejected by user JWT extractors and vice versa |
| `order.created` Kafka events failing deserialization in `shipment-service` | Replaced unescaped `String.format` JSON in `order-service` with Jackson `ObjectMapper` and added `@JsonIgnoreProperties(ignoreUnknown = true)` + fields in `OrderCreatedEvent` |
| Duplicate `Access-Control-Allow-Origin` blocking browser logins behind Gateway | Gated `auth-service` CORS behind `AUTH_CORS_ENABLED` (disabled in Docker Compose where `api-gateway` owns CORS; enabled by default for standalone Render) |
| Overselling, price tampering & duplicate checkout submits | Added conditional `@Modifying` SQL stock decrement, server-side price lookup from `product-service`, rollback compensation, and `Idempotency-Key` handling |
| Privilege escalation via `POST /auth/register` with `role: "ADMIN"` | Blocked `Role.ADMIN` self-registration in `AuthService.register()` (`HTTP 400`) |

## 5. Two-Minute Live Demo Script

1. **Architecture (20s):** Show Eureka (`:8761`) with all 7 registered client services `UP` and briefly explain the single API Gateway (`:8080`).
2. **Supplier & Admin (30s):** Log into `/admin` → show Users, Supplier approval, Delivery KYC review with audit logs, and Analytics (`Placed`/`Delivered` matching totals).
3. **Customer Purchase (35s):** Log into `/customer` → browse deduplicated categories → add item to cart → checkout (mention `Idempotency-Key` and server-side price check) → open 6-stage shipment tracking.
4. **Delivery & Kafka Sync (35s):** Log into `/delivery` → show assigned delivery → advance shipment status through `DELIVERED` → show the Customer order and Delivery assignment automatically synced to `DELIVERED` / `COMPLETED` via Kafka.

## 6. Five-Minute Technical Interview Walkthrough

1. **Domain split:** Why 8 services (`eureka`, `gateway`, `auth`, `product`, `inventory`, `order`, `shipment`, `delivery`) and 6 isolated MySQL schemas.
2. **Discovery & routing:** How React calls only `:8080` while Eureka resolves `lb://SERVICE-NAME`.
3. **Security boundary:** Why user JWTs (`Authorization: Bearer`) and internal service tokens (`X-Internal-Service-Token`) are strictly separated, plus ownership checks (driver can only update assigned shipments, customer can only read own orders).
4. **Consistency without distributed transactions:** Atomic DB stock update + compensating `addStock()` rollback + `Idempotency-Key` + authoritative server pricing.
5. **REST vs Kafka:** Synchronous REST for immediate checks (stock, price, assignment check) and Kafka for decoupled status synchronization (`shipment.status.updated`).
6. **Honest trade-offs:** In-memory idempotency cache (would move to Redis/DB for multi-replica prod), `order.created` consumer currently idempotent log-only, and free-tier Render limits explained transparently.

## 7. Common Interview Questions & Answers

- **Q: How do you prevent overselling when two customers buy the last item simultaneously?**
  - **A:** `InventoryRepository.decrementStockIfAvailable` runs an atomic conditional SQL update `SET quantity = quantity - :qty WHERE productId = :id AND quantity >= :qty`. Only one transaction updates `1` row; the other gets `0` rows updated and receives `HTTP 409 Conflict`.
- **Q: Why use a separate `X-Internal-Service-Token` instead of just forwarding the user's JWT?**
  - **A:** System actions like `auth-service` provisioning a driver profile during registration or `order-service` compensating stock happen without admin privileges on the user's token. Separating `typ=internal, role=SERVICE` ensures internal calls work securely while preventing an internal token from acting as a user or a user token from calling internal-only operations.
- **Q: Why can't you host all 8 services + Kafka on Render's free tier?**
  - **A:** Render free grants 750 instance hrs/month total, 512 MB RAM/container, sleeps after 15 min, and doesn't offer free MySQL or Kafka. So for `$0` hosting only `auth-service` is configured on Render (`render.yaml`) with Vercel hosting the frontend, while the complete 12-container stack runs locally via Docker Compose.
- **Q: How do you handle duplicate Kafka events?**
  - **A:** `shipment-service` checks `findByOrderId` before acting on `order.created`; `order-service` updates status only when `order.getStatus() != newStatus`; `delivery-service` handles `DELIVERED` idempotently.
