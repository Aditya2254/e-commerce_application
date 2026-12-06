package com.aditya2254.ecommerceapp.ordersservice.services;

import com.aditya2254.ecommerceapp.ordersservice.ProductClient;
import com.aditya2254.ecommerceapp.ordersservice.entity.OrderItems;
import com.aditya2254.ecommerceapp.ordersservice.entity.Orders;
import com.aditya2254.ecommerceapp.ordersservice.outbox.OutboxEvent;
import com.aditya2254.ecommerceapp.ordersservice.outbox.OutboxEventRepository;
import com.aditya2254.ecommerceapp.ordersservice.repositories.CartItemsRepository;
import com.aditya2254.ecommerceapp.ordersservice.repositories.OrderItemsRepository;
import com.aditya2254.ecommerceapp.ordersservice.repositories.OrderRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemsRepository orderItemsRepository;
    @Mock
    private ProductClient productClient;
    @Mock
    private CartItemsRepository cartItemsRepository;
    @Mock
    private OutboxEventRepository outboxEventRepository;

    @InjectMocks
    private OrderService orderService;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void asyncOrderStartsPendingAndPersistsCreatedEvent() throws Exception {
        when(orderRepository.saveAndFlush(any(Orders.class))).thenAnswer(invocation -> {
            Orders order = invocation.getArgument(0);
            order.setOrderId(501L);
            return order;
        });

        Orders order = orderService.createOrder("user-1",
                List.of(new OrderItems(11L, 2, 12.5)), "address", "payment", true);

        assertEquals(501L, order.getOrderId());
        assertEquals("PENDING", order.getStatus());
        ArgumentCaptor<OutboxEvent> outbox = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxEventRepository).save(outbox.capture());
        assertEquals("orders.created.v1", outbox.getValue().getTopic());
        var event = objectMapper.readTree(outbox.getValue().getPayload());
        assertEquals("501", event.get("orderId").asText());
        assertEquals(11L, event.get("items").get(0).get("productId").asLong());
    }

    @Test
    void completionRequestWaitsForInventoryCommitEvent() {
        Orders order = order(502L, "RESERVED");
        when(orderRepository.findByIdForUpdate(502L)).thenReturn(Optional.of(order));

        Orders result = orderService.modifyOrder(orderRequest(502L, "Completed"), "user-1", true);

        assertEquals("COMPLETION_PENDING", result.getStatus());
        verify(outboxEventRepository).save(org.mockito.ArgumentMatchers.argThat(
                event -> "orders.completion-requested.v1".equals(event.getTopic())));
    }

    @Test
    void cancellationRequestWaitsForInventoryReleaseEvent() {
        Orders order = order(503L, "PENDING");
        when(orderRepository.findByIdForUpdate(503L)).thenReturn(Optional.of(order));

        Orders result = orderService.modifyOrder(orderRequest(503L, "Cancelled"), "user-1", true);

        assertEquals("CANCELLATION_PENDING", result.getStatus());
        verify(outboxEventRepository).save(org.mockito.ArgumentMatchers.argThat(
                event -> "orders.cancelled.v1".equals(event.getTopic())));
    }

    @Test
    void rejectsModificationFromAnotherUser() {
        Orders order = order(504L, "RESERVED");
        when(orderRepository.findByIdForUpdate(504L)).thenReturn(Optional.of(order));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> orderService.modifyOrder(orderRequest(504L, "Completed"), "other-user", true));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    private Orders order(Long id, String status) {
        Orders order = new Orders();
        order.setOrderId(id);
        order.setUserId("user-1");
        order.setStatus(status);
        return order;
    }

    private Orders orderRequest(Long id, String status) {
        Orders request = new Orders();
        request.setOrderId(id);
        request.setStatus(status);
        return request;
    }
}
