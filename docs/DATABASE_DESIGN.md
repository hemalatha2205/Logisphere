# LogiSphere — Database Design

LogiSphere follows the **database-per-service** pattern on **MySQL 8.0**. All 6 schemas are initialized by [`LogiSphere/init.sql`](../LogiSphere/init.sql) and persisted on the Docker volume `logisphere_mysql_data`. Hibernate uses `spring.jpa.hibernate.ddl-auto=update`.

## Schema & Table Summary

| Database Schema | Owning Service | Tables |
|---|---|---|
| `logisphere_auth_db` | `auth-service` | `users`, `supplier_profiles` |
| `logisphere_product_db` | `product-service` | `products`, `product_images` |
| `logisphere_inventory_db` | `inventory-service` | `inventory` |
| `logisphere_order_db` | `order-service` | `orders`, `order_items`, `order_idempotency_keys` |
| `logisphere_shipment_db` | `shipment-service` | `shipments` |
| `logisphere_delivery_db` | `delivery-service` | `delivery_persons`, `delivery_assignments`, `delivery_kyc_audit_logs` |

## Cross-Service Identifiers (Logical References)

Because schemas are strictly isolated, cross-service references are stored as plain ID columns (no cross-DB foreign keys):
- `supplier_profiles.user_id` → `logisphere_auth_db.users.id`
- `products.supplier_id` → `logisphere_auth_db.users.id`
- `inventory.product_id` → `logisphere_product_db.products.id`
- `orders.customer_id` → `logisphere_auth_db.users.id`
- `order_items.product_id` → `logisphere_product_db.products.id`
- `shipments.order_id` → `logisphere_order_db.orders.id`
- `shipments.customer_id` → `logisphere_auth_db.users.id`
- `delivery_persons.user_id` → `logisphere_auth_db.users.id`
- `delivery_assignments.shipment_id` → `logisphere_shipment_db.shipments.id`
- `delivery_assignments.delivery_person_id` → `logisphere_delivery_db.delivery_persons.id`

## Within-Schema Relationships

- `orders` 1 → N `order_items` (FK managed by JPA `@OneToMany` / `@ManyToOne`)
- `products` 1 → N `product_images` (`@ElementCollection`)
- `delivery_persons` 1 → N `delivery_kyc_audit_logs`

## Cloud Note (Render Free Tier)

There are **zero table name collisions** across all 6 schemas, so free single-database cloud MySQL services (e.g. TiDB Cloud Serverless or Aiven MySQL) can host them together if needed. Currently, `render.yaml` uses in-memory H2 (`MODE=MySQL`) only for `auth-service` — which does **not** persist across restarts.
