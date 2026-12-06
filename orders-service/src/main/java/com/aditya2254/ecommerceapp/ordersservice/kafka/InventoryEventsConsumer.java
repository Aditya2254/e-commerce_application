package com.aditya2254.ecommerceapp.ordersservice.kafka;

import com.aditya2254.ecommerceapp.ordersservice.events.InventoryCommittedEvent;
import com.aditya2254.ecommerceapp.ordersservice.events.InventoryRejectedEvent;
import com.aditya2254.ecommerceapp.ordersservice.events.InventoryReleasedEvent;
import com.aditya2254.ecommerceapp.ordersservice.events.InventoryReservedEvent;
import com.aditya2254.ecommerceapp.ordersservice.entity.Orders;
import com.aditya2254.ecommerceapp.ordersservice.repositories.OrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class InventoryEventsConsumer {

    private static final Log log = LogFactory.getLog(InventoryEventsConsumer.class);

    private final ObjectMapper objectMapper;
    private final OrderRepository orderRepository;

    public InventoryEventsConsumer(ObjectMapper objectMapper, OrderRepository orderRepository) {
        this.objectMapper = objectMapper;
        this.orderRepository = orderRepository;
    }

    @Transactional
    @KafkaListener(topics = TopicNames.INVENTORY_RESERVED_V1)
    public void onInventoryReserved(@Payload String payload) throws Exception {
        InventoryReservedEvent event = objectMapper.readValue(payload, InventoryReservedEvent.class);
        Orders order = findOrder(event.orderId);
        if ("PENDING".equals(order.getStatus())) {
            order.setStatus("RESERVED");
            log.info("Order " + event.orderId + " marked RESERVED");
        }
    }

    @Transactional
    @KafkaListener(topics = TopicNames.INVENTORY_REJECTED_V1)
    public void onInventoryRejected(@Payload String payload) throws Exception {
        InventoryRejectedEvent event = objectMapper.readValue(payload, InventoryRejectedEvent.class);
        Orders order = findOrder(event.orderId);
        if ("PENDING".equals(order.getStatus())) {
            order.setStatus("REJECTED");
            log.info("Order " + event.orderId + " marked REJECTED: " + event.reason);
        }
    }

    @Transactional
    @KafkaListener(topics = TopicNames.INVENTORY_COMMITTED_V1)
    public void onInventoryCommitted(@Payload String payload) throws Exception {
        InventoryCommittedEvent event = objectMapper.readValue(payload, InventoryCommittedEvent.class);
        Orders order = findOrder(event.orderId);
        if ("COMPLETION_PENDING".equals(order.getStatus())) {
            order.setStatus("COMPLETED");
            log.info("Order " + event.orderId + " marked COMPLETED");
        }
    }

    @Transactional
    @KafkaListener(topics = TopicNames.INVENTORY_RELEASED_V1)
    public void onInventoryReleased(@Payload String payload) throws Exception {
        InventoryReleasedEvent event = objectMapper.readValue(payload, InventoryReleasedEvent.class);
        Orders order = findOrder(event.orderId);
        if ("CANCELLATION_PENDING".equals(order.getStatus())) {
            order.setStatus("CANCELLED");
            log.info("Order " + event.orderId + " marked CANCELLED");
        }
    }

    private Orders findOrder(String orderId) {
        if (orderId == null) {
            throw new IllegalArgumentException("Inventory event requires an order ID");
        }
        long id;
        try {
            id = Long.parseLong(orderId);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid order ID in inventory event: " + orderId, exception);
        }
        return orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("Order not found for inventory event: " + orderId));
    }
}
