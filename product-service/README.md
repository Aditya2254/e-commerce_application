# Product Service

Product Service owns the product catalog, stock counts, inventory reservations, and product images. Catalog and reservation data are stored in MySQL. Image objects are stored in S3-compatible storage such as MinIO; image metadata is stored with product data.

## HTTP API

Use the gateway prefix for clients (`/api` is stripped before forwarding); direct service paths are shown in parentheses.

| Method | Gateway path (direct path) | Purpose |
| --- | --- | --- |
| GET | `/api/products` (`/products`) | List products |
| GET | `/api/products/{id}` (`/products/{id}`) | Read a product |
| POST | `/api/products` (`/products`) | Create a product |
| DELETE | `/api/products/{id}` (`/products/{id}`) | Delete a product |
| PUT | `/api/products/{id}/stock` (`/products/{id}/stock`) | Update stock |
| GET | `/api/products/with-images` (`/products/with-images`) | List products with image metadata |
| GET | `/api/products/{id}/with-images` (`/products/{id}/with-images`) | Read a product with images |
| POST | `/api/products/reserve` (`/products/reserve`) | Synchronous inventory reservation (legacy path) |
| POST | `/api/products/rollback` (`/products/rollback`) | Release/rollback a synchronous reservation |
| GET/POST | `/api/products/{id}/images` (`/products/{id}/images`) | List or upload images |
| DELETE | `/api/products/{id}/images/{imageId}` (`/products/{id}/images/{imageId}`) | Delete an image |
| PUT | `/api/products/{id}/images/{imageId}/primary` (`/products/{id}/images/{imageId}/primary`) | Select the primary image |

Image uploads use multipart form data with repeated `files` fields. See [README-IMAGES.md](./README-IMAGES.md) for request examples and storage details.

## Kafka and inventory

Product Service consumes `orders.created.v1`, `orders.cancelled.v1`, and `orders.completion-requested.v1`. It reserves inventory atomically, releases reservations on cancellation, and commits them on completion. It publishes `inventory.reserved.v1`, `inventory.rejected.v1`, `inventory.released.v1`, or `inventory.committed.v1` for Orders Service to consume. Reservation records make duplicate deliveries idempotent.

The synchronous reserve/rollback endpoints remain for the legacy order path.

## Dependencies and configuration

- MySQL default: `localhost:3306/my_db`.
- Kafka default for local JVM runs: `localhost:9092`; Compose containers use `kafka:29092`.
- MinIO default endpoint: `http://localhost:9000`. Configure bucket, region, endpoint, path-style access, and client-facing public URL with `APP_IMAGES_S3_*`; provide `AWS_ACCESS_KEY_ID` and `AWS_SECRET_ACCESS_KEY` securely.
- Default port: `8000`; optional Config Server import defaults to `localhost:8888`.

The startup configurator creates the configured bucket if necessary and applies public-read access to objects. Do not use this bucket for private images without changing its policy.

## Observability

Micrometer Tracing exports HTTP and Kafka listener/publisher observations to Zipkin. Local runs use `http://localhost:9411/api/v2/spans`; Compose uses `http://zipkin:9411/api/v2/spans`. Trace context is propagated through observed Kafka messages, and trace/span IDs appear in application logs.

```bash
./mvnw spring-boot:run
./mvnw test
```
