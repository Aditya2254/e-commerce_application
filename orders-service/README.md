# Orders Service

Orders Service owns shopping carts, order records, and order items. It reads product details from Product Service through Eureka/Feign, persists order state in MySQL, and coordinates inventory through Kafka.

## HTTP API

Routes are exposed through the gateway with `/api` stripped before forwarding.

| Method | Gateway path | Purpose |
| --- | --- | --- |
| GET | `/api/cart` | Read the authenticated user's cart |
| POST | `/api/cart/add` | Add a product and quantity |
| POST | `/api/cart/remove` | Remove a product from the cart |
| POST | `/api/orders` | Create an order from request items or the user's cart |
| GET | `/api/orders` | List orders |
| GET | `/api/orders/{id}` | Read an order and current workflow status |
| PUT | `/api/orders/modify` | Request completion or cancellation |
| GET | `/api/orderItems/{orderId}` | Read order line items |

Order creation accepts `items` (`productId`, `quantity`), `shippingAddress`, and `paymentMethodId`. If `items` is missing or empty, the service uses the authenticated user's cart. `paymentMethodId` is stored as order data; this repository does not include a payment processor.

## Async order lifecycle

`app.features.async-orders` defaults to `true`. Creating an order persists `PENDING` and an `orders.created.v1` outbox event in one DB transaction. A background publisher sends pending outbox rows to Kafka. Product Service reserves all items and acknowledges with `inventory.reserved.v1` or `inventory.rejected.v1`; the order becomes `RESERVED` or `REJECTED`.

For a reserved order, `PUT /api/orders/modify` with `{"orderId": 123, "status": "Completed"}` starts the second stage. The order becomes `COMPLETION_PENDING`, Product Service commits reserved stock, then `inventory.committed.v1` finalizes the order as `COMPLETED`. Using `"Cancelled"` instead requests release; after `inventory.released.v1`, the order becomes `CANCELLED`. The accepted states and messages are documented in the root [README](../README.md).

Kafka consumers retry failures five times before sending the record to a `.DLT` topic. Provision DLT topics or allow Kafka topic creation. Set `app.features.async-orders=false` only when intentionally using the legacy synchronous reservation path.

## Observability

Micrometer Tracing instruments HTTP and Feign calls, plus Kafka publisher/listener observations. Trace context is propagated through observed Kafka messages. Local runs report to `http://localhost:9411/api/v2/spans`; Compose uses `http://zipkin:9411/api/v2/spans`. Search traces at `http://localhost:9411`; trace/span IDs are also included in application logs.

## Dependencies and run

- MySQL default: `localhost:3306/my_db`.
- Kafka default for local JVM runs: `localhost:9092`; Compose containers use `kafka:29092`.
- Eureka default: `http://localhost:8761/eureka/`.
- Default port: `8100`; optional Config Server import defaults to `localhost:8888`.

Start MySQL, Kafka, Eureka, and Product Service first:

```bash
./mvnw spring-boot:run
./mvnw test
```
