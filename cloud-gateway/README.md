# Cloud Gateway

Spring Cloud Gateway is the client-facing entry point. It routes requests to services discovered through Eureka, validates JWTs, forwards authenticated user identity headers, and applies circuit-breaker fallbacks.

## Routes

| Gateway path | Destination |
| --- | --- |
| `/api/auth/**`, `/api/users/**` | User Service |
| `/api/products/**` | Product Service (`/api` is stripped) |
| `/api/orders/**`, `/api/cart/**`, `/api/orderItems/**` | Orders Service (`/api` is stripped) |

The only unauthenticated gateway paths are the exact `POST` endpoints `/api/auth/register`, `/api/auth/login`, and `/api/auth/refresh`. All other requests need `Authorization: Bearer <access-token>`. After validation, the gateway forwards `X-User-ID`, `X-User-Name`, and `X-User-Roles` to the destination service. Do not expose downstream service ports as public APIs.

Circuit breakers forward unavailable downstream requests to the user, product, or order fallback endpoints.

## Observability

Micrometer Tracing exports HTTP request and downstream WebClient spans to Zipkin. Local apps report to `http://localhost:9411/api/v2/spans`; Compose overrides the endpoint to `http://zipkin:9411/api/v2/spans`. Open `http://localhost:9411` to search traces. Spring Boot also adds trace/span correlation IDs to console logs.

## Run and test

Requires Eureka and User Service for discovery/token validation. Default port: `8150`.

```bash
./mvnw spring-boot:run
./mvnw test
```

Optional Config Server import defaults to `http://localhost:8888`; the application can start without it.
