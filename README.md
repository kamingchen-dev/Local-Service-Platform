# Local Service Platform

[![Java 8](https://img.shields.io/badge/Java-8-4c51bf?logo=openjdk&logoColor=white)](#technology-stack)
[![Spring Boot 2.3](https://img.shields.io/badge/Spring%20Boot-2.3-6DB33F?logo=springboot&logoColor=white)](#technology-stack)
[![Build and test](https://github.com/kamingchen-dev/Local-Service-Platform/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/kamingchen-dev/Local-Service-Platform/actions/workflows/ci.yml)

Browse neighborhood shops, reserve vouchers, and share reviews. The English web application and its REST API run from the same Spring Boot service. MySQL stores shops, members, reviews, and orders. Redis supports shop caching, proximity search, check-ins, verification codes, and flash-sale reservations. RabbitMQ handles order persistence and deferred shop-cache invalidation.

## Screenshots

Captured from the running Docker Compose demo with sample data.

![Explore page with shop search, category filters, and three shop cards](screenshots/explore.jpg)

<details>
<summary>View shop details, confirmed orders, and reviews</summary>

### Shop details and vouchers

![Harbour Table with a flash-sale voucher and a regular voucher](screenshots/shop-detail.jpg)

### Confirmed orders

![Order history showing a confirmed flash-sale reservation and a confirmed regular voucher claim](screenshots/orders.jpg)

### Reviews and comments

![Review details with a photo, a like button, and a member comment](screenshots/reviews.jpg)

</details>

## Technology stack

| Area | Technologies |
| --- | --- |
| Backend | Java 8, Spring Boot 2.3, Spring MVC, Spring AMQP, MyBatis-Plus |
| Data | MySQL 8, Redis 8 with Lua, Redisson, Caffeine |
| Messaging | RabbitMQ 4.1 with publisher confirms and a dedicated order recovery queue |
| Web | HTML, CSS, and browser JavaScript served by Spring Boot |
| Build and verification | Maven, JUnit 5, Docker Compose, and a Python 3 smoke test |

## Run the demo

Install Docker with the Compose plugin, then run this command from the repository root.

```sh
docker compose up -d --build --wait
```

Open [the local storefront](http://127.0.0.1:8081). The first startup creates a demo database with English shop, voucher, and review data. Set `APP_PORT` in `.env` if your machine already uses port 8081. The optional settings are listed in `.env.example`.

Select **Use demo account** on the sign-in page or enter one of these local accounts.

| Account | Phone | Password |
| --- | --- | --- |
| Member | `55501001` | `LocalDemo2026!` |
| Shop manager | `55501002` | `LocalDemo2026!` |

The Compose configuration exposes the storefront on loopback. Demo numbers beginning with `55501` receive their verification code on the sign-in form. The application generates a fresh JWT signing key when started in demo mode with an empty key. Restarting with a new key requires signing in again.

Run `docker compose stop` to stop the demo. Start it again with `docker compose up -d`. Compose persists MySQL, Redis, RabbitMQ, and uploaded images in named volumes.

## Explore the application

1. Browse by category or search for **Harbour Table**. **Near Central** sorts shops by distance from Central.
2. Open a shop and reserve a flash-sale voucher. The order page follows the reservation from **Pending** to **Confirmed** after the MySQL insert. Claim a regular voucher to see the synchronous order path.
3. Open **Reviews** to publish a shop review with an optional image, like a review, or add a comment. Open a member profile to follow them and switch to the **Following** feed for new reviews.
4. In **Profile**, change your display name, check in for the day, or sign out. **Orders** shows confirmed orders in pages of 10. The first page also shows pending and rejected reservations from the current browser session.

## How it works

```mermaid
flowchart TD
    A[English storefront] --> B[Spring MVC REST API]
    B --> C[Shop lookup]
    C --> D[Redis shop cache and GEO index]
    C --> E[MySQL]
    B --> F[Flash-sale reservation]
    F --> G[Redis stock, buyer set, and deadline index]
    G --> H[RabbitMQ]
    H --> I[Transactional order consumer]
    I --> E
    H --> K[Order recovery queue]
    K --> L[Check committed order under stock-row lock]
    M[Scheduled reservation reconciliation] --> L
    M --> G
    L --> E
    L --> G
    B --> J[Order status]
    J --> G
    J --> E
```

### Shop and voucher caching

- An uncached shop is read from MySQL and stored in Redis. Missing shops get a two-minute empty-value entry. Logically expired records can serve a stale value while a worker holding a Redisson lock rebuilds the entry.
- Shop updates commit to MySQL before evicting shop and GEO cache entries. An eviction failure sends the invalidation to RabbitMQ for bounded retries. Failed messages go to a dead-letter queue, and the Redis TTL bounds the lifetime of an invalidated entry.
- Regular voucher details are read through Caffeine, Redis, and MySQL in that order. Caffeine entries expire after 60 seconds and Redis entries after 120 seconds.

### Voucher orders

1. The API checks the sale window. Redis Lua checks stock and one-order-per-account eligibility, then decrements stock, marks the buyer, writes `Pending`, and indexes the reservation deadline in a Redis sorted set. A pending record stays indexed until it reaches a terminal state.
2. The API publishes to RabbitMQ and returns an order ID for status lookups. A broker ACK with no returned message confirms broker acceptance. The consumer confirms the order only after MySQL commits the conditional stock decrement and order insert in one transaction. The order ID and a unique member-voucher constraint protect MySQL against duplicate deliveries.
3. The publisher immediately attempts safe compensation if JSON serialization fails before sending. A return, NACK, interrupted connection, or missing confirmation leaves the reservation for reconciliation. When the order consumer exhausts its retries, it waits for confirmation that the message reached the durable recovery queue before acknowledging the original delivery.
4. Recovery and scheduled reconciliation take the same MySQL stock-row lock as the order consumer and check the database first. A stored order is confirmed. An expired reservation with no order, or an unstored order sent for failure recovery, is rejected. The rejection script restores stock and clears the buyer marker and deadline index together. Its `Pending` check makes repeated compensation idempotent.
5. Regular vouchers use a synchronous claim. The order history comes from MySQL, and the API serializes order IDs as strings to preserve their precision in JavaScript.

The reservation deadline defaults to 120 seconds. The reconciler checks up to 100 due entries on each run, with a five-second delay between runs. Failed reconciliation leaves the entry available for the next run or an application restart. The app accepts `LOCAL_SERVICE_SECKILL_RESERVATION_TIMEOUT_MS` and `LOCAL_SERVICE_SECKILL_RECONCILE_DELAY_MS` for overrides. Terminal Redis status entries expire after 24 hours. MySQL retains confirmed orders and remains authoritative for their status.

### Accounts and community

- Passwords use BCrypt. Existing password hashes are upgraded after a successful password sign-in. Verification codes are short-lived and consumed once.
- JWT authentication protects member actions. Signing out revokes the current session in Redis. Manager access is required to create shops and vouchers or edit shop details.
- Reviews support images, comments, likes, and a chronological follower feed. Redis Bitmap tracks daily check-ins and consecutive days.

## REST API

Successful responses use a JSON envelope with `success` and an optional `data` field. Business validation errors include `errorMsg`. Requests that require a session take `Authorization: Bearer <token>`.

| Area | Endpoints |
| --- | --- |
| Authentication | `POST /user/login`, `POST /user/code?phone=...`, `POST /user/password/reset`, `POST /user/logout` |
| Shops | `GET /shop-type/list`, `GET /shop/{id}`, `GET /shop/of/name`, `GET /shop/of/type` |
| Vouchers | `GET /voucher/list/{shopId}`, `GET /voucher/detail/{voucherId}` |
| Orders | `POST /voucher-order/claim/{voucherId}`, `POST /voucher-order/seckill/{voucherId}`, `GET /voucher-order/{id}`, `GET /voucher-order/mine?current=1` |
| Reviews | `GET /blog/hot`, `GET /blog/of/shop`, `GET /blog/of/follow`, `POST /blog`, `PUT /blog/like/{id}` |
| Comments and photos | `GET /blog-comments/{blogId}`, `POST /blog-comments/{blogId}`, `POST /upload/blog` |
| Members | `GET /user/me`, `PUT /user/me`, `PUT /follow/{id}/{isFollow}`, `GET /follow/common/{id}`, `POST /user/sign`, `POST /user/sign/count` |
| Management | `POST /shop`, `PUT /shop`, `POST /voucher`, `POST /voucher/seckill` |

Shop management takes a JSON shop record. A flash-sale voucher also takes a positive `stock` and a UTC `beginTime` and `endTime` in ISO local date-time format. Voucher amounts are integer cents.

The order history endpoint returns the requested page in `data` and the total number of confirmed orders in `total`. The page number starts at 1.

## Verify locally

Use JDK 8 and Maven for the unit tests.

```sh
mvn test
```

With the demo running, use Python 3 to exercise the storefront and its real MySQL, Redis, and RabbitMQ services.

```sh
python3 scripts/smoke.py http://127.0.0.1:8081
```

The smoke test creates sample members, reviews, and voucher orders. Use a disposable demo database for verification. The test checks cold-cache reads, cache invalidation after a shop update, sign-in and sign-out, voucher claims, flash-sale confirmation, duplicate and sold-out handling, order history pagination, and community actions.

The order reliability suite needs a disposable MySQL 8 database seeded with the schema and demo data, plus Redis and RabbitMQ. Set the Spring connection variables in `.env.example` for those services. When running Maven from the host with Compose services, publish their test ports on loopback. Run this suite with the demo application stopped so its workers have exclusive use of the test queues and reservation index.

```sh
RUN_ORDER_RELIABILITY_TESTS=true mvn -Duser.timezone=UTC -Dtest=OrderReliabilityIntegrationTest test
```

The suite covers consumer retries, repeated recovery messages, an ambiguous publish both with and without delivery, serialization failure, expiry, application restart, and races between consumption and reconciliation. Set `RUN_MANUAL_DEMOS=true` with the same service connections and `LOCAL_SERVICE_DEMO_ENABLED=true` to include the original Redis and Redisson exercises in `mvn test`.

For manual development, import [the schema](src/main/resources/db/schema.sql) into a MySQL database and optionally load [demo data](src/main/resources/db/demo.sql) into a fresh local database. Set the Spring datasource, Redis, and RabbitMQ connection variables and provide `LOCAL_SERVICE_JWT_USER_SECRET_KEY` before running `mvn spring-boot:run`. For the disposable sample database, enable `LOCAL_SERVICE_DEMO_ENABLED=true` and set `LOCAL_SERVICE_MANAGER_ID=2`. The schema uses `CREATE TABLE IF NOT EXISTS`, so updates to constraints for an existing database should be applied as a database migration.

## Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/com/localservice` | Controllers, services, persistence, session handling, RabbitMQ producers and consumers, and scheduled reconciliation |
| `src/main/resources/static` | English storefront, JavaScript, styles, and sample images |
| `src/main/resources/db` | MySQL schema and demo data |
| `src/main/resources/*.lua` | Flash-sale reservation, rate limiting, and atomic key operations |
| `src/test` and `scripts/smoke.py` | Unit tests, order reliability tests, and end-to-end demo checks |
| `compose.yaml` and `Dockerfile` | Local services, health checks, and the application image |

## Known limits

- The Compose stack is a loopback demo with sample accounts, exposed demo verification codes, and single instances of MySQL, Redis, and RabbitMQ. Public deployments need separate configuration and a supported application stack.
- Recovery relies on the retained MySQL and Redis data. A normal restart with the named volumes preserves the reservation state. Loss of the Redis data file, or expiry of a legacy reservation before migration, can require manual inventory reconciliation.
- A slow or unavailable RabbitMQ connection can delay the HTTP response. The pending deadline governs recovery when a publish result cannot be established. A request whose response timed out may still have created an order.
- Redis and MySQL changes converge through the order state checks and reconciliation. Review likes and feed updates use separate database and Redis writes and have weaker consistency during failures.

## Reference and Engineering Enhancements

The initial local-services domain model and learning scaffold were adapted from the educational repository [Madgeaaaaa/hmdp](https://github.com/Madgeaaaaa/hmdp) (based on the Heima Dianping Redis tutorial). This repository is maintained as a personal learning and portfolio project; third-party code, libraries, and media remain subject to their original rights and terms.

Key engineering enhancements built in this version:

- **Flash-sale failure recovery & reconciliation**: Added RabbitMQ publisher confirms, a durable failure recovery queue (`OrderRetryRecovery`), scheduled Redis sorted-set reconciliation (`OrderReservationReconciler`), and idempotent Lua confirmation/rejection scripts (`confirm-order.lua`, `reject-order.lua`) coordinated under MySQL `FOR UPDATE` stock-row locks.
- **Post-commit cache consistency**: Moved shop and GEO cache invalidation to Spring `@TransactionalEventListener` after MySQL commit, with Redisson locking and RabbitMQ dead-letter queue (DLQ) retries on failure.
- **Full-stack demo, auth & containerization**: Built a runnable English storefront, JWT + Redis session revocation, role-based access guards (`@ManagerEndpoint`, `@PublicEndpoint`), and a single-command Docker Compose stack (MySQL 8, Redis 8, RabbitMQ 4.1).
- **Automated verification & CI**: Added JUnit 5 unit tests, an 11-scenario order-reliability integration suite (`OrderReliabilityIntegrationTest`), a Python end-to-end smoke script (`scripts/smoke.py`), and GitHub Actions CI.

## Demo photography

The shop listings use sample data and illustrative photography. The demo photos are available under the [Unsplash License](https://unsplash.com/license).

| Demo listing | Photo source |
| --- | --- |
| Harbour Table | [Restaurant interior](https://images.unsplash.com/photo-1517248135467-4c7edcad34c4) |
| Morning Kind Cafe | [Cafe interior](https://images.unsplash.com/photo-1501339847302-ac426a4a7cbb) |
| Lantern Noodle Bar | [Ramen bowl by Michele Blackwell](https://unsplash.com/photos/round-white-bowl-with-ramen-and-egg-rAyCBQTH7ws) |
