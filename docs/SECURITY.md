# LogiSphere — Security & RBAC

## 1. User Authentication

- **Password storage:** BCrypt hashing (`$2a$10$`, verified 60-character hashes in `logisphere_auth_db.users`).
- **Password policy:** Minimum 12 characters, uppercase, lowercase, digit, and special character (`AuthService.validatePasswordPolicy`).
- **Tokens:** Stateless `HS256` JWTs (`jjwt` 0.12.6) issued by `auth-service` containing `sub` (email), `userId`, and `role` (`CUSTOMER`, `SUPPLIER`, `DELIVERY_PERSON`, `ADMIN`).
- **Self-registration hardening:** Public `POST /auth/register` rejects `role: "ADMIN"` with `HTTP 400`.

## 2. Separate Internal Service Authentication

Inter-service REST calls use a dedicated header **`X-Internal-Service-Token`**:
- Signed with the shared `JWT_SECRET` (`HS256`).
- Contains `typ = "internal"`, `role = "SERVICE"`, `iss = <serviceName>`, **5-minute TTL**.
- **Strict isolation:**
  - User token extractors (`extractRole`, `extractUserId`, `extractEmail`) reject tokens with `typ="internal"` or `role="SERVICE"`.
  - Internal token validators (`isValidInternalServiceToken`) reject user JWTs.
  - Endpoints that mutate business status on behalf of humans (e.g. `PUT /shipments/{id}/status`, `POST /orders`, `POST /assignments`) do **not** allow internal service token bypass.

## 3. Role-Based Authorization Summary

- **Customer:** Manage own profile; browse public catalog; create/view only own orders; read only own shipments.
- **Supplier:** Blocked from creating products until `APPROVED` by Admin (`403`); manage only own products/inventory; view only orders containing own products.
- **Delivery Partner:** Read/resubmit only own KYC profile & audit logs; read only own assignments; update shipment status only for assigned shipments.
- **Admin:** User/supplier/KYC governance, global catalog/inventory/orders/shipments, manual & auto assignment, operational alerts & analytics.

## 4. CORS Configuration

- **Docker Compose:** `api-gateway` is the single CORS layer (`http://localhost:*`, `https://*.vercel.app`, `https://*.onrender.com`). `auth-service` runs with `AUTH_CORS_ENABLED=false` to prevent duplicate `Access-Control-Allow-Origin` headers.
- **Standalone Render deployment:** `auth-service` defaults `auth.cors.enabled=true` so Vercel can call it directly.

## 5. Secret & Repository Hygiene Audit

- Zero `.env`, `.pem`, `.key`, `.p12`, `.pfx`, or `.jks` files are tracked in Git.
- **Known remaining hardening items:**
  1. ~~`LogiSphere/backend/auth-service/src/main/resources/application.properties` dev fallback on `jwt.secret`~~ — **Fixed** (now strictly `jwt.secret=${JWT_SECRET}`, matching all other services).
  2. `LogiSphere/.gitlab-ci.yml` uses a dummy password inside ephemeral CI MySQL service containers — move to GitLab masked CI variables.
  3. `LogiSphere/docker-compose.yml` line 36 defaults `${MYSQL_ROOT_PASSWORD:-root}` for local dev convenience — always override via `.env`.
  4. `JwtTokenUtil` reads `JWT_SECRET` from OS env or `-Djwt.secret` (not Spring `application.properties`).
