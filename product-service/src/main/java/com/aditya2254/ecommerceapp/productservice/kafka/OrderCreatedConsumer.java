package com.aditya2254.ecommerceapp.productservice.kafka;

import com.aditya2254.ecommerceapp.productservice.events.OrderCancelledEvent;
import com.aditya2254.ecommerceapp.productservice.events.OrderCompletionRequestedEvent;
import com.aditya2254.ecommerceapp.productservice.events.OrderCreatedEvent;
import com.aditya2254.ecommerceapp.productservice.exceptions.InsufficientStockException;
import com.aditya2254.ecommerceapp.productservice.exceptions.ProductNotFoundException;
import com.aditya2254.ecommerceapp.productservice.service.InventoryReservationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class OrderCreatedConsumer {

    private static final Log log = LogFactory.getLog(OrderCreatedConsumer.class);

    private final ObjectMapper objectMapper;
    private final InventoryReservationService reservationService;

    public OrderCreatedConsumer(ObjectMapper objectMapper, InventoryReservationService reservationService) {
        this.objectMapper = objectMapper;
        this.reservationService = reservationService;
    }

    @KafkaListener(topics = TopicNames.ORDERS_CREATED_V1)
    public void onOrderCreated(@Payload String payload) throws Exception {
        OrderCreatedEvent event = objectMapper.readValue(payload, OrderCreatedEvent.class);
        if (event.orderId == null || event.items == null || event.items.isEmpty()) {
            throw new IllegalArgumentException("orders.created.v1 requires an order ID and items");
        }

        Map<Long, Integer> items = new HashMap<>();
        for (OrderCreatedEvent.Item item : event.items) {
            if (item == null || item.productId == null || item.quantity == null) {
                throw new IllegalArgumentException("orders.created.v1 contains an invalid item");
            }
            items.merge(item.productId, item.quantity, Math::addExact);
        }

        try {
            reservationService.reserveOrder(event.orderId, items);
            log.info("Inventory reserved for order=" + event.orderId);
        } catch (InsufficientStockException | ProductNotFoundException exception) {
            reservationService.rejectOrder(event.orderId, items, exception.getMessage());
            log.info("Inventory rejected for order=" + event.orderId + ": " + exception.getMessage());
        }
    }

    @KafkaListener(topics = TopicNames.ORDERS_CANCELLED_V1)
    public void onOrderCancelled(@Payload String payload) throws Exception {
        OrderCancelledEvent event = objectMapper.readValue(payload, OrderCancelledEvent.class);
        if (event.orderId == null) {
            throw new IllegalArgumentException("orders.cancelled.v1 requires an order ID");
        }
        reservationService.releaseOrder(event.orderId);
    }

    @KafkaListener(topics = TopicNames.ORDERS_COMPLETION_REQUESTED_V1)
    public void onOrderCompletionRequested(@Payload String payload) throws Exception {
        OrderCompletionRequestedEvent event = objectMapper.readValue(payload, OrderCompletionRequestedEvent.class);
        if (event.orderId == null) {
            throw new IllegalArgumentException("orders.completion-requested.v1 requires an order ID");
        }
        reservationService.commitOrder(event.orderId);
    }
}
