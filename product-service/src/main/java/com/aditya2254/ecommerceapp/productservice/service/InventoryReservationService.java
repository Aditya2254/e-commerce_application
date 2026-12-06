package com.aditya2254.ecommerceapp.productservice.service;

import com.aditya2254.ecommerceapp.productservice.entity.OrderReservation;
import com.aditya2254.ecommerceapp.productservice.entity.Product;
import com.aditya2254.ecommerceapp.productservice.entity.ReservationStatus;
import com.aditya2254.ecommerceapp.productservice.events.InventoryCommittedEvent;
import com.aditya2254.ecommerceapp.productservice.events.InventoryRejectedEvent;
import com.aditya2254.ecommerceapp.productservice.events.InventoryReleasedEvent;
import com.aditya2254.ecommerceapp.productservice.events.InventoryReservedEvent;
import com.aditya2254.ecommerceapp.productservice.exceptions.InsufficientStockException;
import com.aditya2254.ecommerceapp.productservice.exceptions.ProductNotFoundException;
import com.aditya2254.ecommerceapp.productservice.kafka.TopicNames;
import com.aditya2254.ecommerceapp.productservice.outbox.OutboxEvent;
import com.aditya2254.ecommerceapp.productservice.outbox.OutboxEventRepository;
import com.aditya2254.ecommerceapp.productservice.repositories.OrderReservationRepository;
import com.aditya2254.ecommerceapp.productservice.repositories.ProductRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Service
public class InventoryReservationService {

    private static final TypeReference<Map<Long, Integer>> ITEM_MAP = new TypeReference<>() {
    };

    private final ProductRepository productRepository;
    private final OrderReservationRepository reservationRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public InventoryReservationService(ProductRepository productRepository,
                                       OrderReservationRepository reservationRepository,
                                       OutboxEventRepository outboxRepository,
                                       ObjectMapper objectMapper) {
        this.productRepository = productRepository;
        this.reservationRepository = reservationRepository;
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void reserveOrder(String orderId, Map<Long, Integer> requestedItems) {
        long id = parseOrderId(orderId);
        Map<Long, Integer> items = validateItems(requestedItems);
        var existing = reservationRepository.findByOrderIdForUpdate(id);
        if (existing.isPresent()) {
            return;
        }

        OrderReservation reservation = new OrderReservation(id, ReservationStatus.PROCESSING, writeItems(items));
        reservation = reservationRepository.saveAndFlush(reservation);

        List<Product> products = lockProducts(items);
        for (Product product : products) {
            int quantity = items.get(product.getId());
            if (product.getStock() - product.getReservedQty() < quantity) {
                throw new InsufficientStockException();
            }
        }
        for (Product product : products) {
            product.setReservedQty(product.getReservedQty() + items.get(product.getId()));
        }
        productRepository.saveAll(products);

        reservation.setStatus(ReservationStatus.RESERVED);
        InventoryReservedEvent event = new InventoryReservedEvent();
        event.orderId = orderId;
        event.items = items.entrySet().stream()
                .map(entry -> new InventoryReservedEvent.Item(entry.getKey(), entry.getValue()))
                .toList();
        outboxRepository.save(outbox(orderId, TopicNames.INVENTORY_RESERVED_V1,
                "inventory.reserved.v1", event));
    }

    @Transactional
    public void rejectOrder(String orderId, Map<Long, Integer> requestedItems, String reason) {
        long id = parseOrderId(orderId);
        Map<Long, Integer> items = validateItems(requestedItems);
        var existing = reservationRepository.findByOrderIdForUpdate(id);
        if (existing.isPresent() && existing.get().getStatus() != ReservationStatus.PROCESSING) {
            return;
        }

        OrderReservation reservation = existing.orElseGet(
                () -> new OrderReservation(id, ReservationStatus.REJECTED, writeItems(items)));
        reservation.setStatus(ReservationStatus.REJECTED);
        reservationRepository.save(reservation);

        InventoryRejectedEvent event = new InventoryRejectedEvent();
        event.orderId = orderId;
        event.reason = reason;
        event.items = items.entrySet().stream()
                .map(entry -> new InventoryRejectedEvent.Item(entry.getKey(), entry.getValue()))
                .toList();
        outboxRepository.save(outbox(orderId, TopicNames.INVENTORY_REJECTED_V1,
                "inventory.rejected.v1", event));
    }

    @Transactional
    public void commitOrder(String orderId) {
        long id = parseOrderId(orderId);
        OrderReservation reservation = reservationRepository.findByOrderIdForUpdate(id)
                .orElseThrow(() -> new IllegalStateException("Inventory reservation does not exist for order " + orderId));
        if (reservation.getStatus() == ReservationStatus.COMMITTED) {
            return;
        }
        if (reservation.getStatus() != ReservationStatus.RESERVED) {
            throw new IllegalStateException("Order " + orderId + " does not have a committable reservation");
        }

        Map<Long, Integer> items = readItems(reservation.getItemsJson());
        List<Product> products = lockProducts(items);
        for (Product product : products) {
            int quantity = items.get(product.getId());
            if (product.getReservedQty() < quantity || product.getStock() < quantity) {
                throw new IllegalStateException("Inventory reservation invariant failed for product " + product.getId());
            }
        }
        for (Product product : products) {
            int quantity = items.get(product.getId());
            product.setReservedQty(product.getReservedQty() - quantity);
            product.setStock(product.getStock() - quantity);
        }
        productRepository.saveAll(products);
        reservation.setStatus(ReservationStatus.COMMITTED);
        outboxRepository.save(outbox(orderId, TopicNames.INVENTORY_COMMITTED_V1,
                "inventory.committed.v1", new InventoryCommittedEvent(orderId)));
    }

    @Transactional
    public void releaseOrder(String orderId) {
        long id = parseOrderId(orderId);
        var existing = reservationRepository.findByOrderIdForUpdate(id);
        if (existing.isEmpty()) {
            reservationRepository.saveAndFlush(
                    new OrderReservation(id, ReservationStatus.RELEASED, writeItems(Map.of())));
            saveReleasedEvent(orderId);
            return;
        }

        OrderReservation reservation = existing.get();
        if (reservation.getStatus() == ReservationStatus.RELEASED
                || reservation.getStatus() == ReservationStatus.COMMITTED) {
            return;
        }
        if (reservation.getStatus() == ReservationStatus.RESERVED) {
            Map<Long, Integer> items = readItems(reservation.getItemsJson());
            List<Product> products = lockProducts(items);
            for (Product product : products) {
                int quantity = items.get(product.getId());
                if (product.getReservedQty() < quantity) {
                    throw new IllegalStateException("Inventory reservation invariant failed for product " + product.getId());
                }
            }
            for (Product product : products) {
                product.setReservedQty(product.getReservedQty() - items.get(product.getId()));
            }
            productRepository.saveAll(products);
        }
        reservation.setStatus(ReservationStatus.RELEASED);
        saveReleasedEvent(orderId);
    }

    private List<Product> lockProducts(Map<Long, Integer> items) {
        List<Long> productIds = new ArrayList<>(items.keySet());
        List<Product> products = productRepository.findAllByIdForUpdate(productIds);
        if (products.size() != productIds.size()) {
            throw new ProductNotFoundException();
        }
        return products;
    }

    private Map<Long, Integer> validateItems(Map<Long, Integer> requestedItems) {
        if (requestedItems == null || requestedItems.isEmpty()) {
            throw new IllegalArgumentException("Order must contain at least one item");
        }
        Map<Long, Integer> items = new TreeMap<>();
        requestedItems.forEach((productId, quantity) -> {
            if (productId == null || productId <= 0 || quantity == null || quantity <= 0) {
                throw new IllegalArgumentException("Product IDs and quantities must be positive");
            }
            items.merge(productId, quantity, Math::addExact);
        });
        return items;
    }

    private long parseOrderId(String orderId) {
        try {
            long id = Long.parseLong(orderId);
            if (id <= 0) {
                throw new NumberFormatException("Order ID must be positive");
            }
            return id;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid order ID: " + orderId, exception);
        }
    }

    private String writeItems(Map<Long, Integer> items) {
        try {
            return objectMapper.writeValueAsString(items);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize reservation items", exception);
        }
    }

    private Map<Long, Integer> readItems(String itemsJson) {
        try {
            return objectMapper.readValue(itemsJson, ITEM_MAP);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not read reservation items", exception);
        }
    }

    private OutboxEvent outbox(String orderId, String topic, String type, Object event) {
        try {
            return new OutboxEvent(orderId, topic, type, objectMapper.writeValueAsString(event));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize " + type, exception);
        }
    }

    private void saveReleasedEvent(String orderId) {
        outboxRepository.save(outbox(orderId, TopicNames.INVENTORY_RELEASED_V1,
                "inventory.released.v1", new InventoryReleasedEvent(orderId)));
    }
}
