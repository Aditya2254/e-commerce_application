package com.aditya2254.ecommerceapp.cloudgateway.config;

import io.micrometer.observation.ObservationRegistry;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class RouteConfig {

    @Bean
    public RouteLocator gatewayRoutes(RouteLocatorBuilder builder) {
        return builder.routes()
                // User Service Routes
                .route("user-service", r -> r.path("/api/auth/**", "/api/users/**")
                        .filters(f -> f.circuitBreaker(config -> config
                                        .setName("user-service-cb")
                                        .setFallbackUri("forward:/fallback/user-service")))
                        .uri("lb://USER-SERVICE"))

                // Product Service Routes
                .route("product-service", r -> r.path("/api/products/**")
                        .filters(f -> f.stripPrefix(1)
                                .circuitBreaker(config -> config
                                        .setName("product-service-cb")
                                        .setFallbackUri("forward:/fallback/product-service")))
                        .uri("lb://PRODUCT-SERVICE"))

                // Order Service Routes
                .route("order-service", r -> r.path("/api/orders/**")
                        .filters(f -> f.stripPrefix(1)
                                .circuitBreaker(config -> config
                                        .setName("order-service-cb")
                                        .setFallbackUri("forward:/fallback/order-service")))
                        .uri("lb://ORDERS-SERVICE"))

                .route("order-cart-service", r -> r.path("/api/cart/**")
                        .filters(f -> f.stripPrefix(1)
                                .circuitBreaker(config -> config
                                        .setName("order-cart-service-cb")
                                        .setFallbackUri("forward:/fallback/order-service")))
                        .uri("lb://ORDERS-SERVICE"))

                .route("order-items-service", r -> r.path("/api/orderItems/**")
                        .filters(f -> f.stripPrefix(1)
                                .circuitBreaker(config -> config
                                        .setName("order-items-service-cb")
                                        .setFallbackUri("forward:/fallback/order-service")))
                        .uri("lb://ORDERS-SERVICE"))

                // API Gateway Fallback Routes
                .route("fallback-route", r -> r.path("/fallback/**")
                        .uri("no://op"))
                .build();
    }

    @Bean
    @LoadBalanced
    public WebClient.Builder loadBalancedWebClientBuilder(ObservationRegistry observationRegistry) {
        return WebClient.builder().observationRegistry(observationRegistry);
    }
}