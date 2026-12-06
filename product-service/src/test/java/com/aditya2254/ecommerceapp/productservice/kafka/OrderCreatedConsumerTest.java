package com.aditya2254.ecommerceapp.productservice.kafka;

import com.aditya2254.ecommerceapp.productservice.exceptions.InsufficientStockException;
import com.aditya2254.ecommerceapp.productservice.service.InventoryReservationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

class OrderCreatedConsumerTest {

    private final InventoryReservationService reservationService = mock(InventoryReservationService.class);
    private final OrderCreatedConsumer consumer =
            new OrderCreatedConsumer(new ObjectMapper(), reservationService);

    @Test
    void insufficientStockEmitsAnInventoryRejection() throws Exception {
        doThrow(new InsufficientStockException())
                .when(reservationService).reserveOrder("701", Map.of(11L, 2));

        consumer.onOrderCreated("""
                {"orderId":"701","items":[{"productId":11,"quantity":2,"price":12.5}]}
                """);

        verify(reservationService).rejectOrder("701", Map.of(11L, 2), "Not enough stock available");
    }
}
