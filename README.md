# Local Service Platform

Browse neighborhood shops, reserve vouchers, and share reviews. The English web application and its REST API run from the same Spring Boot service. MySQL stores shops, members, reviews, and orders. Redis supports shop caching, proximity search, check-ins, verification codes, and flash-sale reservations. RabbitMQ handles order persistence and deferred shop-cache invalidation.

## Run the demo

Install Docker with the Compose plugin, then run these commands from the repository root.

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
    F --> G[Redis Lua stock and duplicate check]
    G --> H[RabbitMQ]
    H --> I[Transactional order consumer]
    I --> E
    B --> J[Order status]
    J --> D
    J --> E
```

### Shop and voucher caching

- An uncached shop is read from MySQL and stored in Redis. Missing shops get a two-minute empty-value entry. Logically expired records can serve a stale value while a worker holding a Redisson lock rebuilds the entry.
- Shop updates commit to MySQL before evicting shop and GEO cache entries. An eviction failure sends the invalidation to RabbitMQ for bounded retries. Failed messages go to a dead-letter queue, and the Redis TTL bounds the lifetime of an invalidated entry.
- Regular voucher details are read through Caffeine, Redis, and MySQL in that order. Caffeine entries expire after 60 seconds and Redis entries after 120 seconds.

### Voucher orders

- Redis Lua checks stock and one-order-per-account eligibility together, reserves stock, and records the pending order. The service then publishes the order to RabbitMQ.
- The consumer applies a conditional stock decrement and inserts the order in one MySQL transaction. Confirmed status is read from the persisted order, and API order IDs are strings so browsers retain the full value.
- When the order consumer runs out of retries, it waits for RabbitMQ to confirm delivery to a durable recovery queue. The recovery consumer checks for a committed order under the same MySQL stock-row lock. If the order was never stored, Redis Lua marks it `Rejected`, restores the reserved stock, and clears the duplicate-order check in one operation. Replayed failures leave the inventory and order state as they are.
- Regular vouchers use a direct claim, with one order per account and voucher. Flash-sale ordering also checks the activity window on the server.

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

For manual development, import [the schema](src/main/resources/db/hmdp.sql) into a MySQL database and optionally load [demo data](src/main/resources/db/demo.sql) into a fresh local database. Set the Spring datasource, Redis, and RabbitMQ connection variables and provide `HMDP_JWT_USER_SECRET_KEY` before running `mvn spring-boot:run`. For the disposable sample database, enable `HMDP_DEMO_ENABLED=true` and set `HMDP_MANAGER_ID=2`. The schema uses `CREATE TABLE IF NOT EXISTS`, so updates to constraints for an existing database should be applied as a database migration.

## Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/com/hmdp` | Controllers, services, persistence, session handling, and RabbitMQ consumers |
| `src/main/resources/static` | English storefront, JavaScript, styles, and sample images |
| `src/main/resources/db` | MySQL schema and demo data |
| `src/main/resources/*.lua` | Flash-sale reservation, rate limiting, and atomic key operations |
| `src/test` and `scripts/smoke.py` | Unit tests and end-to-end demo checks |
