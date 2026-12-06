# Postman API test suite

## Import

1. In Postman, choose **Import** and select both `e-commerce-api.postman_collection.json` and `e-commerce-local.postman_environment.json`.
2. Select the **E-commerce Local** environment.
3. Set its `testPassword` variable to a password accepted by User Service. No credentials or tokens are included in these files.
4. Ensure the complete local stack is running and reachable at `http://localhost:8150` (or change `baseUrl`).
5. Open **E-commerce API - Automated Integration Suite**, choose **Run**, and run the entire collection in listed order.

The sequence registers a unique user, logs in, refreshes the token, tests the profile and invalid-token behavior, creates a temporary product, exercises catalog/image reads and stock updates, tests cart operations, and drives the asynchronous reserve/cancel and reserve/complete order workflows. The order status checks poll while the outbox and Kafka consumers run. The final cleanup request removes the temporary product created by this run.

## Requirements and effects

- Start Eureka, User, Product, Orders, Gateway, MySQL, Kafka, Redis, MinIO, and Zipkin as configured by the root Compose stack.
- Registration leaves a new user account in MySQL for each collection run; the project has no user-delete endpoint.
- The temporary test product is deleted by the final request. If the run stops before cleanup, find it by its `Postman test product` name and remove it manually.
- Postman collections cannot upload a file without a local file selection. Image list and product-with-images read endpoints are covered; multipart image upload is intentionally excluded.
- The suite uses real requests and mutates local application data. Run it against a development/test database, not production.

## Running selectively

Folders separate authentication, product/catalog, async order workflow, and cleanup tests. If you rerun only a later folder, its environment variables (`accessToken`, `productId`, and order IDs) must already be populated by earlier requests.

The collection uses the public gateway (`/api/...`) and bearer token automatically for protected routes. The three auth requests explicitly disable bearer auth.
