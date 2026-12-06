# Naming Server

This module runs the standalone Netflix Eureka registry used by the gateway and service-to-service clients. Services register their application names and resolve one another through discovery.

- Default port: `8761`
- Local dashboard: `http://localhost:8761`
- Eureka server does not register itself or fetch another registry.

## Observability

Actuator and Micrometer Tracing export server request spans to Zipkin. The local endpoint is `http://localhost:9411/api/v2/spans`; Compose uses `http://zipkin:9411/api/v2/spans`. Trace/span correlation IDs are included in application logs.

Start it before the gateway and discovery clients:

```bash
./mvnw spring-boot:run
```

Run module tests with `./mvnw test`.
