package com.aditya2254.ecommerceapp.ordersservice.kafka;

import com.aditya2254.ecommerceapp.ordersservice.entity.Orders;
import com.aditya2254.ecommerceapp.ordersservice.repositories.OrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InventoryEventsConsumerTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final InventoryEventsConsumer consumer =
            new InventoryEventsConsumer(new ObjectMapper(), orderRepository);

    @Test
    void inventoryReservedMovesPendingOrderToReserved() throws Exception {
        Orders order = order(601L, "PENDING");
        when(orderRepository.findByIdForUpdate(601L)).thenReturn(Optional.of(order));

        consumer.onInventoryReserved("{\"orderId\":\"601\"}");

        assertEquals("RESERVED", order.getStatus());
    }

    @Test
    void inventoryCommitAcknowledgementCompletesOrder() throws Exception {
        Orders order = order(602L, "COMPLETION_PENDING");
        when(orderRepository.findByIdForUpdate(602L)).thenReturn(Optional.of(order));

        consumer.onInventoryCommitted("{\"orderId\":\"602\"}");

        assertEquals("COMPLETED", order.getStatus());
    }

    @Test
    void inventoryReleaseAcknowledgementCancelsOrder() throws Exception {
        Orders order = order(603L, "CANCELLATION_PENDING");
        when(orderRepository.findByIdForUpdate(603L)).thenReturn(Optional.of(order));

        consumer.onInventoryReleased("{\"orderId\":\"603\"}");

        assertEquals("CANCELLED", order.getStatus());
    }

    private Orders order(Long id, String status) {
        Orders order = new Orders();
        order.setOrderId(id);
        order.setStatus(status);
        return order;
    }
}
