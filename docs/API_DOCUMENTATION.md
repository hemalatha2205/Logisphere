# LogiSphere — API Documentation

All external calls go through the API Gateway (`http://localhost:8080`). Protected endpoints require `Authorization: Bearer <jwt>`. Internal service endpoints accept `X-Internal-Service-Token` (signed `HS256`, `typ=internal`, `role=SERVICE`).

> Only endpoints actually implemented in controllers are documented below.

## 1. Auth Service (`/auth/**` — port `8082`)

| Method | Path | Access | Notes |
|---|---|---|---|
| `POST` | `/auth/register` | Public | Customer registration (`role: "ADMIN"` rejected with `400`) |
| `POST` | `/auth/login` | Public | Returns JWT token, `userId`, `email`, `role`, `name` |
| `POST` | `/auth/register/supplier` | Public | Registers supplier (`PENDING` status) |
| `POST` | `/auth/register/delivery` | Public | Registers driver & provisions KYC via internal token |
| `GET` | `/auth/profile` | Authenticated | Current user profile |
| `PUT` | `/auth/profile` | Authenticated | Update current user profile |
| `PUT` | `/auth/change-password` | Authenticated | Change password (enforces password policy) |
| `POST` | `/auth/account/deactivate` | Authenticated | Deactivate own account |
| `GET` | `/auth/suppliers/approved` | Public | List approved suppliers |
| `GET` | `/auth/suppliers/public/{id}` | Public | Public storefront profile |
| `GET` | `/auth/supplier/{id}` | `ADMIN` / owning `SUPPLIER` | Restricted supplier profile |
| `GET` | `/auth/users` | `ADMIN` | List all users |
| `GET` | `/auth/suppliers` | `ADMIN` | List all supplier profiles |
| `PUT` | `/auth/suppliers/{id}/verify?status=...` | `ADMIN` | Approve/reject supplier |
| `GET` | `/auth/test` | Authenticated | JWT verification test endpoint |

## 2. Product Service (`/products/**` — port `8083`)

| Method | Path | Access | Notes |
|---|---|---|---|
| `GET` | `/products` | Public | List all products |
| `GET` | `/products/{id}` | Public | Product details |
| `GET` | `/products/search?name=...` | Public | Case-insensitive name search |
| `GET` | `/products/category/{category}` | Public | Case-insensitive category filter |
| `GET` | `/products/supplier/{supplierId}` | Public (Suppliers restricted to own ID) | List products by supplier |
| `POST` | `/products` | `ADMIN` / `APPROVED SUPPLIER` | Create product (requires name, desc, category, price > 0, qty >= 0, image) |
| `PUT` | `/products/{id}` | `ADMIN` / owning `SUPPLIER` | Update product |
| `DELETE` | `/products/{id}` | `ADMIN` / owning `SUPPLIER` | Delete product (`401`/`403`/`404` enforced) |

## 3. Inventory Service (`/inventory/**` — port `8084`)

| Method | Path | Access | Notes |
|---|---|---|---|
| `GET` | `/inventory/{productId}` | Public | Current stock for product |
| `GET` | `/inventory` | `ADMIN` | All inventory records |
| `POST` | `/inventory` | `ADMIN` / owning `SUPPLIER` | Create inventory record |
| `POST` | `/inventory/{productId}/add?quantity=N` | `ADMIN` / owning `SUPPLIER` / Internal Service | Add stock (`N > 0`; used for rollback compensation) |
| `POST` | `/inventory/{productId}/remove?quantity=N` | `ADMIN` / owning `SUPPLIER` / Internal Service | Atomic conditional decrement (`409` if insufficient) |

## 4. Order Service (`/orders/**` — port `8085`)

| Method | Path | Access | Notes |
|---|---|---|---|
| `POST` | `/orders` | `CUSTOMER` (own ID) / `ADMIN` | Accepts optional `Idempotency-Key` header; uses authoritative price from `product-service`; compensates stock on failure |
| `GET` | `/orders/{id}` | `ADMIN` / owning `CUSTOMER` / `SUPPLIER` / `DELIVERY_PERSON` | Single order details |
| `GET` | `/orders` | `ADMIN` | All orders |
| `GET` | `/orders/customer/{customerId}` | `ADMIN` / owning `CUSTOMER` | Customer order history |
| `GET` | `/orders/supplier/{supplierId}` | `ADMIN` / owning `SUPPLIER` | Orders containing supplier's products |

## 5. Shipment Service (`/shipments/**` — port `8086`)

| Method | Path | Access | Notes |
|---|---|---|---|
| `POST` | `/shipments?orderId=&customerId=&customerName=&deliveryAddress=` | Internal Service / `ADMIN` | Creates shipment (`LOGI-XXXXXXXX`, status `CREATED`) |
| `GET` | `/shipments` | `ADMIN` | All shipments |
| `GET` | `/shipments/{id}` | `ADMIN` / owning `CUSTOMER` / assigned `DELIVERY_PERSON` / Internal Service | Shipment details |
| `GET` | `/shipments/order/{orderId}` | Same as above | Shipment by order ID |
| `PUT` | `/shipments/{id}/status?status=...` | `ADMIN` / assigned `DELIVERY_PERSON` | Sequential transitions only; publishes `shipment.status.updated` |

## 6. Delivery Service (`/delivery-persons/**`, `/assignments/**` — port `8087`)

| Method | Path | Access | Notes |
|---|---|---|---|
| `POST` | `/delivery-persons` | Internal Service / `ADMIN` | Register delivery person |
| `POST` | `/delivery-persons/provision` | Internal Service / `ADMIN` | Idempotent KYC profile provisioning from `auth-service` |
| `GET` | `/delivery-persons` | `ADMIN` | All delivery partners |
| `GET` | `/delivery-persons/{id}` | `ADMIN` / owning `DELIVERY_PERSON` | KYC profile details |
| `GET` | `/delivery-persons/user/{userId}` | `ADMIN` / owning `DELIVERY_PERSON` | Profile by auth `userId` |
| `PUT` | `/delivery-persons/{id}/verify` | `ADMIN` | Legacy/param KYC status update |
| `POST` | `/delivery-persons/{id}/review-decision` | `ADMIN` | KYC decision with mandatory notes for reject/info/suspend |
| `PUT` | `/delivery-persons/{id}/resubmit` | `ADMIN` / owning `DELIVERY_PERSON` | Resubmit KYC after action required |
| `GET` | `/delivery-persons/{id}/audit-logs` | `ADMIN` / owning `DELIVERY_PERSON` | KYC audit trail |
| `GET` | `/delivery-persons/{id}/assignments` | `ADMIN` / owning `DELIVERY_PERSON` / Internal Service | Driver assignments |
| `GET` | `/delivery-persons/user/{userId}/assignments` | `ADMIN` / owning `DELIVERY_PERSON` / Internal Service | Assignments by auth `userId` |
| `POST` | `/assignments?shipmentId=&deliveryPersonId=&trackingNumber=` | `ADMIN` | Manual assignment (requires `APPROVED` driver) |
| `POST` | `/assignments/auto-assign?shipmentId=&trackingNumber=` | `ADMIN` / Internal Service | Assigns approved driver with lowest active workload |
| `GET` | `/assignments/{id}` | `ADMIN` / assigned `DELIVERY_PERSON` / Internal Service | Assignment details |
| `GET` | `/assignments/shipment/{shipmentId}` | `ADMIN` / assigned `DELIVERY_PERSON` / Internal Service | Assignment by shipment ID |
| `GET` | `/assignments/delivery-person/{deliveryPersonId}/workload` | `ADMIN` / owning `DELIVERY_PERSON` / Internal Service | Count of active assignments |

## 7. Health & Metrics (All 8 Services)

- `GET /actuator/health` — Service health (`UP`)
- `GET /actuator/info` — Application metadata
- `GET /actuator/prometheus` — Micrometer Prometheus scrape endpoint
