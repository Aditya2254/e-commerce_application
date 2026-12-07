# E-commerce Microservices

A Java/Spring Boot e-commerce backend organized as five independently runnable services. The repository has no frontend or payment-processing service.

## Architecture

```text
Client
  |
  v
Cloud Gateway (8150) -- validates JWTs and adds user identity headers
  |                 \
  |                  +--> User Service (8110) --> MySQL + Redis cache
  +--> Product Service (8000) -----------------> MySQL + MinIO
  +--> Orders Service (8100) --> MySQL + transactional outbox
                                  |          ^
                                  v          |
                                 Kafka ------+

Naming Server / Eureka (8761) provides service discovery.
Orders Service also calls Product Service through Eureka/Feign for catalog lookup.
All services export Micrometer traces to Zipkin (9411).
```

The gateway is the intended client entry point. Authentication, product, cart, and order routes are routed to their owning service. Services register with Eureka; the gateway and Orders Service use discovery rather than fixed service addresses.

HTTP requests and the Kafka producer/listener workflow are instrumented. Spring Boot includes trace and span correlation IDs in application log lines. Zipkin stores and displays traces; it is not a centralized log store, so logs remain available through each process or `docker compose logs`.

The scheduled outbox publishers run outside the original HTTP request context, so an outbox event starts a new trace at publication; Kafka spans are correlated from the producer onward. The local Zipkin container uses in-memory storage, so its trace history is lost if the container is recreated.

### Modules

| Module | Responsibility | Default port | Details |
| --- | --- | ---: | --- |
| [cloud-gateway](./cloud-gateway/README.md) | API routing, JWT validation, user identity forwarding, circuit-breaker fallbacks | 8150 | |
| [naming-server](./naming-server/README.md) | Eureka service registry | 8761 | |
| [user-service](./user-service/README.md) | Registration, login, JWTs, user profiles, Redis caching | 8110 | |
| [product-service](./product-service/README.md) | Product catalog, inventory reservations, image storage, Kafka consumers | 8000 | [Image API details](./product-service/README-IMAGES.md) |
| [orders-service](./orders-service/README.md) | Cart, orders, outbox publishing, reservation workflow | 8100 | |

## Order and inventory workflow

Async reservations are enabled by default (`app.features.async-orders=true`).

1. `POST /api/orders` persists an order as `PENDING` and writes `orders.created.v1` to the transactional outbox in the same MySQL transaction.
2. The outbox publisher sends the event to Kafka. Product Service reserves the complete set of requested items atomically and emits `inventory.reserved.v1` or `inventory.rejected.v1`.
3. Orders Service consumes the result and moves the order to `RESERVED` or `REJECTED`.
4. Completing a reserved order with `PUT /api/orders/modify` and `status: "Completed"` changes it to `COMPLETION_PENDING` and emits `orders.completion-requested.v1`. Product Service commits the reservation (decrements stock and reserved quantity), then acknowledges with `inventory.committed.v1`; the order becomes `COMPLETED`.
5. Cancelling with `status: "Cancelled"` emits `orders.cancelled.v1`. Product Service releases the reservation without decrementing stock and acknowledges with `inventory.released.v1`; the order becomes `CANCELLED`.

Inventory reservation records make duplicate deliveries idempotent. Failed Kafka consumption is retried five times before the record is sent to its `.DLT` topic; ensure dead-letter topics can be created or provision them in advance. Set `app.features.async-orders=false` in Orders Service only when intentionally using the legacy synchronous reservation path.

## API overview

Requests should normally go through `http://localhost:8150`. The gateway requires a bearer token on every route except the exact registration, login, and refresh endpoints.

| Method | Gateway path | Purpose |
| --- | --- | --- |
| POST | `/api/auth/register` | Register a user and receive tokens |
| POST | `/api/auth/login` | Authenticate and receive tokens |
| POST | `/api/auth/refresh` | Refresh an access token |
| GET | `/api/users/profile` | Read the authenticated profile |
| GET, POST | `/api/products`, `/api/products/{id}` | Browse or create products |
| GET | `/api/products/with-images`, `/api/products/{id}/with-images` | Read products and images |
| GET, POST | `/api/products/{id}/images` | List or upload product images |
| PUT | `/api/products/{id}/stock` | Update stock |
| GET, POST, PUT | `/api/cart`, `/api/cart/add`, `/api/cart/remove` | Read or modify the authenticated user's cart |
| POST | `/api/orders` | Create from request items or, if omitted, the user's cart |
| GET | `/api/orders`, `/api/orders/{id}` | Read orders |
| PUT | `/api/orders/modify` | Request order completion or cancellation |
| GET | `/api/orderItems/{orderId}` | Read an order's line items |

For image upload, send multipart form data with one or more files under the `files` field. See [product image documentation](./product-service/README-IMAGES.md) for all image endpoints.

## Requirements and configuration

- Java 17+ and the included Maven Wrapper in each module.
- Docker with Compose for the containerized infrastructure/services.
- MySQL 8, Kafka, MinIO, Redis (user cache), Eureka, and Zipkin. Config Server imports are optional; no Config Server module is included here.
- The default local MySQL URL uses database `my_db` on `localhost:3306`. Create that database (or override `SPRING_DATASOURCE_URL`) and provide credentials through `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. Hibernate updates tables at startup; it does not create the MySQL database itself.
- Local Kafka uses `localhost:9092`; MinIO uses `localhost:9000` (console `9001`); Redis uses `localhost:6379`.

Never commit credentials. For local JVM runs, use environment variables or an untracked local configuration file. Relevant settings include:

| Setting | Used by | Notes |
| --- | --- | --- |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | User, Product, Orders | Use a database already created in MySQL |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | Product, Orders | `localhost:9092` for JVMs; `kafka:29092` for Compose containers |
| `SPRING_DATA_REDIS_HOST`, `SPRING_DATA_REDIS_PORT` | User | Local default is `localhost:6379` |
| `ZIPKIN_ENDPOINT` | All services | Local default `http://localhost:9411/api/v2/spans`; Compose uses `http://zipkin:9411/api/v2/spans` |
| `JWT_SECRET` | User | Base64-encoded key; use a strong key suitable for HS256 |
| `APP_IMAGES_S3_BUCKET`, `APP_IMAGES_S3_REGION`, `APP_IMAGES_S3_ENDPOINT`, `APP_IMAGES_S3_PATH_STYLE_ACCESS`, `APP_IMAGES_S3_PUBLIC_BASE_URL` | Product | For Compose, the internal MinIO endpoint is `http://minio:9000`; public URLs must be reachable by clients |
| `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` | Product | MinIO/S3 credentials; supply securely |

Product Service creates the configured image bucket on startup and applies a public-read object policy. Do not upload private images to that bucket without changing the storage policy.
Sampling is configured at 100% for local development; lower `management.tracing.sampling.probability` for production traffic.

## Run locally (JVM services)

Create the MySQL database and ensure the credentials and service endpoints above are configured. The root Compose file defines MySQL, Redis, MinIO, Kafka, and Zipkin; start those dependencies with:

```bash
docker compose --env-file ./secrets.env up -d mysql-db redis minio kafka zipkin
```

The root `secrets.env` is used for Compose interpolation even when starting only selected services; create it locally with the variables listed under [Run with Docker Compose](#run-with-docker-compose). Keep it out of version control. Zipkin's UI is at `http://localhost:9411`. If you already run these dependencies locally, keep using those instances instead of starting duplicate containers.

In separate terminals, from the repository root, start the services in this order:

```bash
cd naming-server && ./mvnw spring-boot:run
cd user-service && ./mvnw spring-boot:run
cd product-service && ./mvnw spring-boot:run
cd orders-service && ./mvnw spring-boot:run
cd cloud-gateway && ./mvnw spring-boot:run
```

The second and subsequent commands each run in a new terminal. Start dependencies before application services; start the gateway last. Eureka is available at `http://localhost:8761`, and client traffic goes to `http://localhost:8150`.
The IntelliJ `local` profile uses MySQL at `localhost:3307`, matching `docker-compose.local.yaml`; it reads local passwords and JWT/MinIO/Redis secrets from the corresponding files in `secrets/`. Set `MYSQL_DATABASE` and `MYSQL_USER` in the run configuration as needed. Containerized services continue to connect to MySQL on the Compose network at `mysql-db:3306`.

## Run with Docker Compose

The Compose file starts Kafka, MySQL, MinIO, Redis, Zipkin, Eureka, and the four application services. Redis is available to Compose services as `redis:6379` and to host-run JVMs at `localhost:6379`; its data is stored in the Compose-managed `redis-data` volume. The file uses prebuilt, versioned application images; it does not build them. Create a root-level, untracked `secrets.env` and set these variables to values appropriate for your environment:

```text
MYSQL_ROOT_PASSWORD
MYSQL_DATABASE
MYSQL_USER
MYSQL_PASSWORD
JWT_SECRET
MINIO_ROOT_USER
MINIO_ROOT_PASSWORD
APP_IMAGES_S3_BUCKET
APP_IMAGES_S3_REGION
APP_IMAGES_S3_ENDPOINT
APP_IMAGES_S3_PATH_STYLE_ACCESS
APP_IMAGES_S3_PUBLIC_BASE_URL
```

`JWT_SECRET` must be a strong Base64-encoded key. For a new local stack, the database/bucket can be named `ecommerce`/`product-images`, the Compose-internal MinIO endpoint is `http://minio:9000`, path-style access should be enabled, and a client-facing public base URL should use the host-published MinIO endpoint and bucket path (for example `http://localhost:9000/product-images`). The MySQL, MinIO, and application credentials must agree.
MinIO stores objects in `./minIO/product-images`; keep that directory if you need to retain existing product images.

Then pull/start the stack and inspect service health/logs. Zipkin is available at `http://localhost:9411`:

```bash
docker compose --env-file ./secrets.env pull
docker compose --env-file ./secrets.env up -d
docker compose --env-file ./secrets.env ps
docker compose --env-file ./secrets.env logs -f cloud-gateway
```

Redis is owned by this repository's root Compose file; User Service waits for it to become healthy and connects over the Compose network. Host-run JVM services use `localhost:6379`. Do not expose service ports publicly in production; route external traffic through a protected gateway and use production-grade secret management.

To run locally built code in containers, build each image with its module's Jib plugin; the generated image tags match those pinned in Compose:

```bash
(cd naming-server && ./mvnw -DskipTests package jib:dockerBuild)
(cd product-service && ./mvnw -DskipTests package jib:dockerBuild)
(cd orders-service && ./mvnw -DskipTests package jib:dockerBuild)
(cd user-service && ./mvnw -DskipTests package jib:dockerBuild)
(cd cloud-gateway && ./mvnw -DskipTests package jib:dockerBuild)
docker compose --env-file ./secrets.env up -d
```

`docker compose down` stops and removes the containers but preserves named volumes. Avoid `docker compose down -v` unless you intend to delete persisted MySQL/Kafka/MinIO data.

## Build and test

There is no root Maven aggregator; run tests from each module:

```bash
(cd cloud-gateway && ./mvnw test)
(cd naming-server && ./mvnw test)
(cd user-service && ./mvnw test)
(cd product-service && ./mvnw test)
(cd orders-service && ./mvnw test)
```

For a focused inventory regression test:

```bash
cd product-service && ./mvnw -Dtest=InventoryReservationServiceTest test
```
