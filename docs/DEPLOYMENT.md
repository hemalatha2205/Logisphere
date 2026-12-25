# LogiSphere — Deployment Guide & Cloud Readiness Audit

*Last verified: 2026-12-25*

## 1. Current Deployment Status

| Target | Status | Verified Details |
|---|---|---|
| **Local Docker Compose (Full 12-container stack)** | **READY** | All 8 microservices, MySQL 8.0 (6 schemas), Kafka, ZooKeeper, and React SPA run via `docker compose up -d` |
| **Vercel Frontend (`https://logisphere-green.vercel.app`)** | **LIVE (UI only)** | Verified `HTTP 200` on 2026-12-25; requires `VITE_API_BASE_URL` pointing to a live backend gateway |
| **Render Auth Demo (`https://logisphere-auth.onrender.com`)** | **BLOCKED (404)** | `/actuator/health` returned `HTTP 404` (`x-render-routing: no-server`) on 2026-12-25; `render.yaml` deploys **`auth-service` only** (not the 8-service backend) |
| **Complete 8-Service + MySQL + Kafka Cloud Deployment** | **BLOCKED (External Account / Hosting)** | No cloud CLI/account credentials are available in this environment; requires user account authorization/setup below |

> **Important:** Deploying `render.yaml` alone provides authentication demo endpoints only — it is **not** a complete LogiSphere backend deployment. Full product, inventory, order, shipment, delivery, and Kafka workflows require all 8 microservices, MySQL (6 schemas), and Kafka.

---

## 2. Cloud Provider Evaluation (Verified December 2026)

### Compute / Container Hosting

| Provider | Tier / Pricing | RAM / CPU | Sleep / Persistence | Full 8-Service + MySQL + Kafka Fit |
|---|---|---|---|---|
| **Render (Free)** | `$0/mo`, **750 instance hrs/mo** shared across workspace, 5 GB egress, 500 build mins | 512 MB RAM / ~0.1 CPU per container | Sleeps after **15 min idle** (~1 min cold start); ephemeral disk | **NO** — 8+ always-on services burn ~192 hrs/day (~3.5 days/mo quota); no free MySQL or Kafka |
| **Railway (Hobby)** | `$5/mo` min (incl. `$5` credit); `$10/GB RAM/mo`, `$20/vCPU/mo`, `$0.15/GB volume/mo`, `$0.05/GB egress` | Up to 48 GB RAM / 48 vCPU per service | Always-on; persistent volumes supported | **YES (Paid)** — ~5–8 GB total RAM for 8 JVMs + MySQL + Kafka/ZooKeeper ≈ **`$55–$90+/mo`** depending on active CPU |
| **Oracle Cloud Always Free (Ampere A1 ARM)** | **`$0/mo`** (1,500 OCPU hrs + 9,000 GB hrs/mo) | **2 OCPUs / 12 GB RAM** *(reduced from former 4 OCPU / 24 GB)* | Always-on; persistent block storage | **YES (Best Free Full-Stack Option)** — fits the entire Docker Compose stack on 1 VM (requires card signup verification, ARM capacity, and ARM64 image verification) |
| **Hetzner VPS (8 GB RAM)** | Shared vCPU (CX/CAX): **~€8–€11+/mo** (excl. VAT & IPv4); Dedicated (CCX): **~€35–€42+/mo** | 8 GB RAM | Always-on; persistent NVMe | **YES (Best Predictable Paid Option)** — simplest full-stack host running `docker compose` directly |

### Managed MySQL Options

| Provider | Free Tier Status | Details |
|---|---|---|
| **TiDB Cloud Serverless (Starter)** | **ACTIVE (`$0/mo`)** | 25 GiB row + 25 GiB columnar storage, 250M RUs/mo; MySQL wire-compatible; scales to zero |
| **Aiven for MySQL** | **RETIRED** | New free services stopped Nov 6, 2026; existing free instances shut down Dec 21, 2026. Paid Developer tier starts ~`$5/mo` |
| **Render Postgres** | Free (expires) | Not MySQL-compatible and expires 30 days after creation |

### Managed Apache Kafka Options

| Provider | Free Tier Status | Details |
|---|---|---|
| **Aiven for Apache Kafka** | **SUNSETTING (Jan 16, 2027)** | Free tier deprecated and retiring; not viable for long-term free deployments |
| **Upstash Kafka** | **DISCONTINUED** | Officially deprecated/discontinued |
| **Confluent Cloud** | Trial credits only | No permanent free tier (`~$400` short-term credit; card generally required) |
| **Redpanda Serverless** | Trial credits only | No permanent free tier (`~$100` / 30-day trial) |
| **Self-hosted Kafka (Docker Compose)** | Included in VM cost | Recommended for both Oracle Always Free and Hetzner VPS deployments |

---

## 3. Recommended Deployment Architectures

### Option 1 — Complete Stack on One VM + Vercel (Recommended)
Deploy **all 8 microservices + MySQL 8.0 + ZooKeeper + Kafka** on either:
- **Oracle Cloud Always Free Ampere A1 (2 OCPU / 12 GB RAM, `$0/mo`)**, or
- **Hetzner Cloud CX/CAX 8 GB VPS (~€8–€11+/mo)**,

and keep the React SPA on **Vercel (`https://logisphere-green.vercel.app`)**.

**External steps required (user action):**
1. Provision an Ubuntu 22.04/24.04 VM (8–12 GB RAM) and attach a domain/DNS record (e.g., `api.<your-domain>`).
2. Install Docker + Docker Compose plugin and a TLS reverse proxy (Caddy or Nginx + Certbot) forwarding HTTPS `443` → `localhost:8080` (`api-gateway`).
3. Clone the `release/phase2-security-docs` branch and create `LogiSphere/.env` from `LogiSphere/.env.example`:
   - Generate a strong random `JWT_SECRET` (32+ bytes Base64; **shared across all 6 business services**).
   - Set strong `MYSQL_ROOT_PASSWORD`.
   - Set `AUTH_CORS_ENABLED=false` (so `api-gateway` owns CORS without duplicate headers).
   - Verify `CorsConfig` allows `https://logisphere-green.vercel.app`.
4. Start the stack: `docker compose up -d --build`. *(If using ARM64 on Oracle A1, verify/pull multi-arch images or adjust `confluentinc/cp-kafka` image tag if needed.)*
5. Verify HTTPS health: `https://api.<your-domain>/actuator/health`.
6. In **Vercel Dashboard → Project Settings → Environment Variables**, set:
   - `VITE_API_BASE_URL=https://api.<your-domain>`
   and redeploy the frontend.
7. Run end-to-end smoke checks: register/login, browse products, checkout, inventory deduction, shipment tracking, delivery status sync, supplier & admin portals.

### Option 2 — Auth-Only Free Demo (`render.yaml` + TiDB Cloud Starter + Vercel)
- **Cost:** `$0/mo`
- **Scope:** Authentication (`register`, `login`, JWT, profile) **only** — does **not** run Product, Inventory, Order, Shipment, Delivery, or Kafka.
- **Note:** Current `render.yaml` uses in-memory H2 (`jdbc:h2:mem:logisphere_auth_db`), which resets users on sleep/restart. For persistent users on the auth demo, create a free **TiDB Cloud Serverless (Starter)** database and override on Render:
  - `SPRING_DATASOURCE_URL=jdbc:mysql://<host>:4000/logisphere_auth_db?sslMode=VERIFY_IDENTITY`
  - `SPRING_DATASOURCE_USERNAME=<user>`
  - `SPRING_DATASOURCE_PASSWORD=<password>`
  - `JWT_SECRET` (auto-generated by `render.yaml`)
  - `EUREKA_CLIENT_ENABLED=false`
  - `AUTH_CORS_ENABLED=true` (default when not behind `api-gateway`)

---

## 4. Production Environment Variable Checklist

| Variable | Services | Notes |
|---|---|---|
| `JWT_SECRET` | All 6 business services | Required, 32+ chars, identical across services; **no dev fallback in `auth-service`** |
| `SPRING_DATASOURCE_URL` | All 6 business services | One schema per service (`logisphere_*_db`) |
| `SPRING_DATASOURCE_USERNAME` / `PASSWORD` | All 6 business services | Never commit; store in `.env` or secret manager |
| `KAFKA_BOOTSTRAP_SERVERS` | `order`, `shipment`, `delivery` | `kafka:9092` inside Docker network |
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | All 7 clients | `http://eureka-server:8761/eureka/` inside Docker |
| `SERVICE_*_URL` | `auth`, `product`, `inventory`, `order`, `shipment` | Service-to-service base URLs (`http://<service>:<port>`) |
| `AUTH_CORS_ENABLED` | `auth-service` | `false` behind `api-gateway`; `true` standalone |
| `VITE_API_BASE_URL` | Vercel frontend | Public HTTPS URL of `api-gateway` (no trailing slash) |

---

## 5. Production Readiness Checklist

- [x] Multi-stage `Dockerfile`s across all 8 backend services + Nginx frontend
- [x] `axiosConfig.js` reads `VITE_API_BASE_URL` before any fallback
- [x] `AUTH_CORS_ENABLED` flag prevents duplicate CORS headers behind `api-gateway`
- [x] Dev `JWT_SECRET` fallback removed from `auth-service/src/main/resources/application.properties`
- [x] `/actuator/health` and `/actuator/prometheus` exposed on all 8 services
- [x] Root `.gitignore` excludes `.env`, `target/`, `node_modules/`, and `dist/`
- [ ] Provision cloud VM / managed services (user account authorization required)
- [ ] Configure HTTPS reverse proxy & set Vercel `VITE_API_BASE_URL` to live gateway URL
- [ ] Verify live production end-to-end workflows after deployment

---

## 6. Rollback Instructions

- **Local / VPS Docker Compose:** `git checkout <previous-commit>` → `docker compose up -d --build` (preserves `logisphere_mysql_data`; **never** pass `-v`).
- **Vercel Frontend:** Deployments tab → select previous healthy deployment → **Promote to Production / Redeploy**.
- **Render (if using auth demo):** Deploys tab → select previous healthy deploy → **Rollback to this deploy**.
