# Local Service Platform

## Overview

Local Service Platform is a Spring Boot backend for a local-services application. It provides shop discovery, voucher and flash-sale ordering, user authentication, social feeds, follows, likes, and daily check-ins.

The project demonstrates Redis caching, Lua-based atomic validation, RabbitMQ asynchronous order persistence, database transactions, distributed ID generation, geospatial search, and multi-level caching.

This is a learning and portfolio project. Some production concerns—such as reliable message delivery, cross-instance cache invalidation, and automated cache preloading—remain future work and are documented below.

## Tech Stack

- Java 8
- Spring Boot 2.3.12
- Spring MVC and Spring AOP
- MySQL
- MyBatis-Plus and MyBatis XML
- Redis with Spring Data Redis and Lettuce
- Redis Lua scripts
- RabbitMQ with Spring AMQP
- Caffeine
- Redisson
- JJWT
- Maven

## Core Features

- Phone verification-code login backed by Redis, with JWT-based request authentication
- Shop detail queries with Redis caching
- Shop search by category, name, and geographic distance
- Standard voucher and flash-sale voucher management
- Redis-backed flash-sale stock reservation and duplicate-order prevention
- RabbitMQ-based asynchronous voucher order persistence
- Blog publishing, likes, popular-blog queries, and follower feeds
- Follow, unfollow, and common-follow queries
- Daily check-ins and consecutive check-in counting with Redis Bitmap
- Annotation-driven sliding-window rate limiting

## Backend Highlights

### Redis Caching

Shop detail lookup uses a reusable `CacheClient`. The codebase contains:

- Cache pass-through with short-lived null values for nonexistent records
- Logical expiration for hot shop entries
- Asynchronous cache reconstruction guarded by a Redis mutex
- JSON serialization of cached domain objects

The active shop-detail path uses logical expiration and expects cache entries to be preloaded. A cold-cache fallback and automated preload process are listed as future improvements.

### Flash Sale Ordering

Flash-sale requests follow a reservation-first workflow:

1. A request-level rate limiter runs through Spring AOP.
2. The authenticated user and voucher ID are passed to a Redis Lua script.
3. Redis atomically validates stock and one-order-per-user eligibility.
4. A Redis-backed ID generator creates the order ID.
5. The order is published to RabbitMQ.
6. A consumer conditionally decrements MySQL stock and inserts the order.

The HTTP response returns an order ID after the message is submitted; database persistence completes asynchronously.

### Redis + Lua Atomic Validation

The flash-sale Lua script executes the following operations as one Redis command:

- Read the voucher stock
- Reject an out-of-stock request
- Check whether the user has already reserved the voucher
- Decrement Redis stock
- Add the user to the voucher's order Set

A separate Lua script powers sliding-window rate limiting with a Redis sorted set, while another performs ownership-checked Redis lock release.

### RabbitMQ Asynchronous Order Processing

`MQSender` publishes serialized voucher orders to a topic exchange using the `seckill.message` routing key. `MQReceiver` consumes from `seckillQueue` and performs the database work.

The consumer checks for an existing user-voucher order, performs a conditional stock update (`stock > 0`), and saves the order. The consumer method is transactional, so the database stock update and order insert share one local MySQL transaction.

Publisher confirms, dead-letter handling, and Redis compensation for failed delivery are not implemented yet.

### Cache Penetration and Cache Breakdown Protection

`CacheClient` demonstrates two complementary strategies:

- **Cache penetration:** cache a short-lived empty value when a database record does not exist.
- **Cache breakdown:** use logical expiration and a mutex so one worker rebuilds a hot entry while other requests continue using the stale value.

The project also contains a mutex-based shop query implementation for comparison, although logical expiration is the active shop-detail strategy.

### Cache Consistency

Shop updates write to MySQL and then delete the corresponding Redis entry. This follows the Cache Aside pattern and provides eventual consistency between the database and cache.

The current implementation does not retry failed cache deletion and does not coordinate Redis invalidation with Caffeine across multiple application instances.

### Multi-Level Cache with Caffeine + Redis

Voucher detail lookup uses three levels:

1. Caffeine local cache
2. Redis distributed cache
3. MySQL

Caffeine entries expire after 60 seconds, and Redis voucher entries expire after 120 seconds. Voucher update invalidation and cross-instance local-cache invalidation are not implemented yet.

### Additional Redis Data Structures

- **GEO:** nearby shop queries ordered by distance
- **ZSet:** blog likes, follower feeds, and sliding-window rate limiting
- **Set:** follow relationships and flash-sale duplicate-order checks
- **Bitmap:** monthly daily check-ins
- **String/counter:** verification codes, cached JSON, stock, locks, and distributed ID sequences

## Flash Sale Architecture

```mermaid
flowchart LR
    A["Client"] --> B["VoucherOrderController"]
    B --> C["RateLimiterAspect"]
    C --> D["VoucherOrderServiceImpl"]
    D --> E["Redis Lua script"]
    E -->|"out of stock or duplicate"| F["Rejected response"]
    E -->|"reservation accepted"| G["RedisIdWorker"]
    G --> H["MQSender"]
    H --> I["seckillExchange"]
    I -->|"seckill.message"| J["seckillQueue"]
    J --> K["MQReceiver"]
    K --> L["Check existing order"]
    L --> M["Conditional MySQL stock update"]
    M --> N["Insert voucher order"]
```

Redis reservation and RabbitMQ/MySQL persistence are separate consistency boundaries. The current implementation does not compensate Redis when message publication or database persistence fails.

## Project Structure

```text
src/main/java/com/hmdp
├── config/       Spring MVC, MyBatis-Plus, RabbitMQ, Caffeine, and Redisson configuration
├── controller/   REST endpoints
├── dto/          Request and response objects
├── entity/       MyBatis-Plus database entities
├── limiter/      Rate-limit annotation, AOP advice, and exception
├── mapper/       MyBatis-Plus mapper interfaces
├── properties/   External configuration binding
├── rebbitmq/     RabbitMQ producer and consumer
├── service/      Service interfaces
├── service/impl/ Business logic
└── utils/        Cache, JWT, Redis ID, lock, validation, and user-context utilities

src/main/resources
├── db/           MySQL schema
├── mapper/       Custom MyBatis XML
├── application.yaml
├── limiter.lua
├── seckill.lua
└── unlock.lua
```

## Database

The main tables are:

- `tb_user` and `tb_user_info`: user identity and profile data
- `tb_shop_type` and `tb_shop`: shop categories and shops
- `tb_voucher`: standard voucher information
- `tb_seckill_voucher`: flash-sale stock and activity time, sharing the voucher ID
- `tb_voucher_order`: voucher orders linked to users and vouchers
- `tb_blog` and `tb_blog_comments`: blog posts and comment data
- `tb_follow`: user follow relationships

Relationships are represented by ID columns rather than database foreign-key constraints. The supplied SQL file contains table definitions only; create your own local development data after importing it.

## Getting Started

### 1. Requirements

- JDK 8
- Maven 3.x
- MySQL 5.7 or a compatible MySQL version
- Redis with GEO command support
- RabbitMQ

### 2. MySQL Setup

1. Create a database named `hmdp`, or choose another name and update the datasource URL.
2. Import the table definitions from `src/main/resources/db/hmdp.sql`.
3. Create the local shops, users, and vouchers needed for the flows you want to test.
4. Use a dedicated application database account rather than a privileged administrator account.

### 3. Redis Setup

Start Redis and configure its host, port, and password through Spring Boot configuration. Flash-sale vouchers initialize their Redis stock when created through the voucher API.

Nearby-shop GEO data and logical-expiration shop data currently require explicit preload steps. The existing test class contains development utilities for loading GEO data and one shop cache entry.

### 4. RabbitMQ Setup

Start RabbitMQ and provide the connection settings. Spring declares the following resources at startup:

- Topic exchange: `seckillExchange`
- Queue: `seckillQueue`
- Binding pattern: `seckill.#`
- Producer routing key: `seckill.message`

### 5. Configure the Application

Set the environment variables described in the [Configuration](#configuration) section before starting the application.

### 6. Run the Application

```bash
mvn spring-boot:run
```

The application listens on port `8081` by default.

To verify compilation without starting infrastructure services:

```bash
mvn compile
```

## Configuration

Spring Boot properties can be overridden with environment variables. Do not commit real credentials or signing secrets.

```bash
export SPRING_DATASOURCE_URL='jdbc:mysql://127.0.0.1:3306/hmdp?useSSL=false&serverTimezone=UTC'
export SPRING_DATASOURCE_USERNAME='hmdp_app'
export SPRING_DATASOURCE_PASSWORD='<database-password>'

export SPRING_REDIS_HOST='127.0.0.1'
export SPRING_REDIS_PORT='6379'
export SPRING_REDIS_PASSWORD='<redis-password>'

export SPRING_RABBITMQ_HOST='127.0.0.1'
export SPRING_RABBITMQ_PORT='5672'
export SPRING_RABBITMQ_USERNAME='<rabbitmq-user>'
export SPRING_RABBITMQ_PASSWORD='<rabbitmq-password>'

export HMDP_JWT_ADMIN_SECRET_KEY='<random-admin-signing-secret>'
export HMDP_JWT_USER_SECRET_KEY='<random-user-signing-secret>'
export HMDP_IMAGE_UPLOAD_DIR='uploads'
```

An example variable list is provided in `.env.example`. `RedissonConfig` reuses the Spring Redis host, port, and password properties.

## Future Improvements

- Add RabbitMQ publisher confirms, return handling, bounded retries, and a dead-letter queue
- Add Redis compensation when asynchronous order persistence fails
- Enforce one order per user and voucher with a database unique constraint
- Validate flash-sale start and end times in the reservation workflow
- Add an asynchronous order-status query instead of treating message submission as completion
- Add automated Redis GEO and logical-cache preloading
- Add cold-cache fallback to the active logical-expiration shop query
- Use ownership-safe locking consistently or standardize on Redisson
- Add Caffeine and Redis invalidation for voucher updates and multiple application instances
- Replace salted MD5 password handling with a modern password hash
- Add Testcontainers-based integration tests for MySQL, Redis, Lua, and RabbitMQ
- Add a small synthetic development-data fixture
- Upgrade Java, Spring Boot, the database driver, and serialization dependencies

## Acknowledgements

The original domain model and learning exercises were adapted from the **Heima Dianping (黑马点评)** educational project used in the [Heima Programmer Redis course](https://www.bilibili.com/video/BV1cr4y1671t). A commonly referenced course-code mirror is available at [cs001020/hmdp](https://github.com/cs001020/hmdp).

This repository extends and reorganizes that foundation with additional JWT authentication, RabbitMQ order processing, Caffeine caching, and annotation-driven Redis rate limiting.

Before redistributing derived source code or data, the original course or repository license and attribution requirements should be verified and retained. Third-party libraries remain subject to their respective licenses.

Repository owner: [kamingchen-dev](https://github.com/kamingchen-dev)
