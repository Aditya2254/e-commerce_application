# User Service

User Service owns account registration, authentication, JWT issuance/refresh, and the authenticated user profile. User records are stored in MySQL; Redis is used as a user cache.

## HTTP API

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/api/auth/register` | Register a user and return access/refresh tokens |
| POST | `/api/auth/login` | Authenticate and return access/refresh tokens |
| POST | `/api/auth/refresh` | Exchange a refresh token for a new access token |
| GET | `/api/users/profile` | Return the authenticated profile |

Use the gateway (`http://localhost:8150`) for normal client requests. The gateway makes the three auth endpoints public and requires a bearer token elsewhere.

## Dependencies and configuration

- MySQL on `localhost:3306` by default; the default database name is `my_db`.
- Redis on `localhost:6379` for host-run JVMs. The root Compose file provides Redis as the `redis` service; the User Service Compose container connects to `redis:6379`.
- Configure database connection with `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD`.
- `JWT_SECRET` must be a strong Base64-encoded key suitable for HS256. Configure token lifetimes with `jwt.expiration` and `jwt.refresh-expiration`.
- Optional Eureka registry defaults to `http://localhost:8761/eureka/`; Config Server import is optional.

## Observability

Micrometer Tracing exports HTTP spans to Zipkin at `http://localhost:9411/api/v2/spans` for local runs (`http://zipkin:9411/api/v2/spans` in Compose). Trace/span correlation IDs appear in application logs.

Default service port: `8110`. Start Eureka and MySQL first.

```bash
./mvnw spring-boot:run
./mvnw test
```
