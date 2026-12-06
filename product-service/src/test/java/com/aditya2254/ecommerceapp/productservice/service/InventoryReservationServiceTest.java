package com.aditya2254.ecommerceapp.productservice.service;

import com.aditya2254.ecommerceapp.productservice.entity.OrderReservation;
import com.aditya2254.ecommerceapp.productservice.entity.Product;
import com.aditya2254.ecommerceapp.productservice.entity.ReservationStatus;
import com.aditya2254.ecommerceapp.productservice.exceptions.InsufficientStockException;
import com.aditya2254.ecommerceapp.productservice.outbox.OutboxEvent;
import com.aditya2254.ecommerceapp.productservice.outbox.OutboxEventRepository;
import com.aditya2254.ecommerceapp.productservice.repositories.OrderReservationRepository;
import com.aditya2254.ecommerceapp.productservice.repositories.ProductRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryReservationServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private OrderReservationRepository reservationRepository;
    @Mock
    private OutboxEventRepository outboxRepository;

    private InventoryReservationService service;

    @BeforeEach
    void setUp() {
        service = new InventoryReservationService(
                productRepository, reservationRepository, outboxRepository, new ObjectMapper());
    }

    @Test
    void reservesInventoryAndWritesReservedEventOnce() throws Exception {
        Product product = product(11L, 10, 0);
        OrderReservation managedReservation = new OrderReservation(
                101L, ReservationStatus.PROCESSING, "{\"11\":3}");
        when(reservationRepository.findByOrderIdForUpdate(101L)).thenReturn(Optional.empty());
        when(reservationRepository.saveAndFlush(org.mockito.ArgumentMatchers.any(OrderReservation.class)))
                .thenReturn(managedReservation);
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(product));

        service.reserveOrder("101", Map.of(11L, 3));

        assertEquals(3, product.getReservedQty());
        assertEquals(10, product.getStock());
        ArgumentCaptor<OrderReservation> reservation = ArgumentCaptor.forClass(OrderReservation.class);
        verify(reservationRepository).saveAndFlush(reservation.capture());
        assertEquals(ReservationStatus.PROCESSING, reservation.getValue().getStatus());
        assertEquals(ReservationStatus.RESERVED, managedReservation.getStatus());
        ArgumentCaptor<OutboxEvent> outbox = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepository).save(outbox.capture());
        assertEquals("inventory.reserved.v1", outbox.getValue().getTopic());
        assertEquals(11L, new ObjectMapper().readTree(outbox.getValue().getPayload())
                .get("items").get(0).get("productId").asLong());
    }

    @Test
    void duplicateOrderCreatedDoesNotReserveOrPublishAgain() {
        OrderReservation reservation = new OrderReservation(
                102L, ReservationStatus.RESERVED, "{\"11\":3}");
        when(reservationRepository.findByOrderIdForUpdate(102L)).thenReturn(Optional.of(reservation));

        service.reserveOrder("102", Map.of(11L, 3));

        verify(productRepository, never()).findAllByIdForUpdate(anyCollection());
        verify(outboxRepository, never()).save(org.mockito.ArgumentMatchers.any(OutboxEvent.class));
    }

    @Test
    void insufficientStockRejectsWholeBatchWithoutChangingInventory() {
        Product available = product(11L, 10, 0);
        Product unavailable = product(12L, 2, 1);
        when(reservationRepository.findByOrderIdForUpdate(103L)).thenReturn(Optional.empty());
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(available, unavailable));

        assertThrows(InsufficientStockException.class,
                () -> service.reserveOrder("103", Map.of(11L, 3, 12L, 2)));

        assertEquals(0, available.getReservedQty());
        assertEquals(1, unavailable.getReservedQty());
        verify(productRepository, never()).saveAll(org.mockito.ArgumentMatchers.<Product>anyList());
        verify(outboxRepository, never()).save(org.mockito.ArgumentMatchers.any(OutboxEvent.class));
    }

    @Test
    void commitsReservedStockAndIsIdempotent() {
        OrderReservation reservation = new OrderReservation(
                104L, ReservationStatus.RESERVED, "{\"11\":2}");
        Product product = product(11L, 5, 2);
        when(reservationRepository.findByOrderIdForUpdate(104L))
                .thenReturn(Optional.of(reservation), Optional.of(reservation));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(product));

        service.commitOrder("104");
        service.commitOrder("104");

        assertEquals(3, product.getStock());
        assertEquals(0, product.getReservedQty());
        assertEquals(ReservationStatus.COMMITTED, reservation.getStatus());
        verify(outboxRepository).save(org.mockito.ArgumentMatchers.argThat(
                (OutboxEvent event) -> "inventory.committed.v1".equals(event.getTopic())));
    }

    @Test
    void releasesReservationWithoutDecrementingStockAndIsIdempotent() {
        OrderReservation reservation = new OrderReservation(
                106L, ReservationStatus.RESERVED, "{\"11\":2}");
        Product product = product(11L, 5, 2);
        when(reservationRepository.findByOrderIdForUpdate(106L))
                .thenReturn(Optional.of(reservation), Optional.of(reservation));
        when(productRepository.findAllByIdForUpdate(anyCollection())).thenReturn(List.of(product));

        service.releaseOrder("106");
        service.releaseOrder("106");

        assertEquals(5, product.getStock());
        assertEquals(0, product.getReservedQty());
        assertEquals(ReservationStatus.RELEASED, reservation.getStatus());
        verify(outboxRepository).save(org.mockito.ArgumentMatchers.argThat(
                (OutboxEvent event) -> "inventory.released.v1".equals(event.getTopic())));
    }

    @Test
    void cancelBeforeReservationCreatesTerminalRecordAndPreventsLateReservation() {
        when(reservationRepository.findByOrderIdForUpdate(105L))
                .thenReturn(Optional.empty(), Optional.of(new OrderReservation(
                        105L, ReservationStatus.RELEASED, "{}")));

        service.releaseOrder("105");
        service.reserveOrder("105", Map.of(11L, 1));

        verify(reservationRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(
                (OrderReservation reservation) -> reservation.getStatus() == ReservationStatus.RELEASED));
        verify(productRepository, never()).findAllByIdForUpdate(anyCollection());
        verify(outboxRepository).save(org.mockito.ArgumentMatchers.argThat(
                (OutboxEvent event) -> "inventory.released.v1".equals(event.getTopic())));
    }

    private Product product(long id, int stock, int reserved) {
        Product product = new Product();
        product.setId(id);
        product.setStock(stock);
        product.setReservedQty(reserved);
        return product;
    }
}
