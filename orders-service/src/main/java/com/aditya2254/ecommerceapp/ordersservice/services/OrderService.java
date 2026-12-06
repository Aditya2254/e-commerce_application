package com.aditya2254.ecommerceapp.ordersservice.services;

import com.aditya2254.ecommerceapp.ordersservice.ProductClient;
import com.aditya2254.ecommerceapp.ordersservice.dataaccess.OrderItemRequest;
import com.aditya2254.ecommerceapp.ordersservice.dto.InventoryReservationRequest;
import com.aditya2254.ecommerceapp.ordersservice.dto.ProductDTO;
import com.aditya2254.ecommerceapp.ordersservice.entity.CartItems;
import com.aditya2254.ecommerceapp.ordersservice.entity.Orders;
import com.aditya2254.ecommerceapp.ordersservice.entity.OrderItems;
import com.aditya2254.ecommerceapp.ordersservice.events.OrderCancelledEvent;
import com.aditya2254.ecommerceapp.ordersservice.events.OrderCompletionRequestedEvent;
import com.aditya2254.ecommerceapp.ordersservice.events.OrderCreatedEvent;
import com.aditya2254.ecommerceapp.ordersservice.kafka.TopicNames;
import com.aditya2254.ecommerceapp.ordersservice.repositories.CartItemsRepository;
import com.aditya2254.ecommerceapp.ordersservice.repositories.OrderItemsRepository;
import com.aditya2254.ecommerceapp.ordersservice.repositories.OrderRepository;
import com.aditya2254.ecommerceapp.ordersservice.outbox.OutboxEvent;
import com.aditya2254.ecommerceapp.ordersservice.outbox.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Component
public class OrderService {

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    OrderItemsRepository orderItemsRepository;
    @Autowired
    private ProductClient productClient;
    @Autowired
    private CartItemsRepository cartItemsRepository;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private ObjectMapper objectMapper;

    public ProductDTO addToCart(
            OrderItemRequest orderItem,
            String userId) {
        ProductDTO product;
        try{
            product = productClient.getProduct(orderItem.getProductId());
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to get product details");
        }
        /*     already doing this at the time of order creation
        if (product.stock() < orderItem.getQuantity()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Insufficient stock for product: " + product.name());
        }*/
        // Check if the product is already in the cart
        List<CartItems> existingItems = cartItemsRepository.findByUserIdAndProductId(userId, orderItem.getProductId());
        if(existingItems.isEmpty()) {
            CartItems cartItem = new CartItems();
            cartItem.setUserId(userId);
            cartItem.setProductId(orderItem.getProductId());
            cartItem.setQuantity(orderItem.getQuantity());
            cartItem.setPrice(product.price());
            cartItemsRepository.saveAndFlush(cartItem);
        } else {
            // If the product is already in the cart, update the quantity
            CartItems existingCartItem = existingItems.get(0);
            existingCartItem.setQuantity(existingCartItem.getQuantity() + orderItem.getQuantity());
            cartItemsRepository.saveAndFlush(existingCartItem);
        }
        return product;
    }


    @Transactional
    public Orders createOrder(String userId, List<OrderItems> orderItems, String shippingAddress,
                              String paymentMethodId, boolean asyncOrdersEnabled) {
        double total = orderItems.stream()
                .mapToDouble(item -> item.getPrice() * item.getQuantity())
                .sum();

        Orders orders = new Orders();
        orders.setUserId(userId);
        orders.setTotal(total);
        orders.setStatus(asyncOrdersEnabled ? "PENDING" : "ACTIVE");
        orders.setShippingAddress(shippingAddress);
        orders.setPaymentMethodId(paymentMethodId);
        Orders savedOrders = orderRepository.saveAndFlush(orders);

        orderItems.forEach(item -> item.setOrderId(savedOrders.getOrderId()));
        orderItemsRepository.saveAll(orderItems);
        cartItemsRepository.deleteByUserId(userId);

        if (asyncOrdersEnabled) {
            List<OrderCreatedEvent.Item> items = orderItems.stream()
                    .map(item -> new OrderCreatedEvent.Item(
                            item.getProductId(), item.getQuantity(), item.getPrice()))
                    .toList();
            OrderCreatedEvent event = new OrderCreatedEvent(
                    savedOrders.getOrderId().toString(), userId, shippingAddress, paymentMethodId, items);
            saveOutbox(savedOrders.getOrderId().toString(), TopicNames.ORDERS_CREATED_V1,
                    "orders.created.v1", event);
        }
        return savedOrders;
    }


    @Transactional
    public Orders modifyOrder(Orders orders, String userId, boolean asyncOrdersEnabled) {
        Orders existingOrder = orderRepository.findByIdForUpdate(orders.getOrderId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        if (!existingOrder.getUserId().equals(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not authorized to modify this order");
        }

        // Update the shipping address if provided
        if (orders.getShippingAddress() != null) {
            existingOrder.setShippingAddress(orders.getShippingAddress());
        }

        String requestedStatus = orders.getStatus();
        if (requestedStatus != null && !requestedStatus.isBlank()) {
            if ("cancelled".equalsIgnoreCase(requestedStatus)) {
                if (asyncOrdersEnabled) {
                    if (!"PENDING".equals(existingOrder.getStatus()) && !"RESERVED".equals(existingOrder.getStatus())) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Only pending or reserved orders can be cancelled");
                    }
                    existingOrder.setStatus("CANCELLATION_PENDING");
                    saveOutbox(existingOrder.getOrderId().toString(), TopicNames.ORDERS_CANCELLED_V1,
                            "orders.cancelled.v1",
                            new OrderCancelledEvent(existingOrder.getOrderId().toString(), "Cancelled by customer"));
                } else {
                    if (!"ACTIVE".equalsIgnoreCase(existingOrder.getStatus())) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Order cannot be cancelled");
                    }
                    InventoryReservationRequest reservationRequest = new InventoryReservationRequest(
                            orderItemsRepository.findByOrderId(existingOrder.getOrderId()).stream()
                                    .collect(java.util.stream.Collectors.toMap(
                                            OrderItems::getProductId, OrderItems::getQuantity, Integer::sum))
                    );
                    try {
                        productClient.rollbackInventory(reservationRequest);
                    } catch (Exception exception) {
                        String errorMessage = exception.getMessage() != null
                                ? exception.getMessage() : "Failed to rollback inventory";
                        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, errorMessage, exception);
                    }
                    existingOrder.setStatus("CANCELLED");
                }
            } else if ("completed".equalsIgnoreCase(requestedStatus)) {
                if (asyncOrdersEnabled) {
                    if (!"RESERVED".equals(existingOrder.getStatus())) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                                "Only reserved orders can be completed");
                    }
                    existingOrder.setStatus("COMPLETION_PENDING");
                    saveOutbox(existingOrder.getOrderId().toString(),
                            TopicNames.ORDERS_COMPLETION_REQUESTED_V1,
                            "orders.completion-requested.v1",
                            new OrderCompletionRequestedEvent(existingOrder.getOrderId().toString()));
                } else {
                    if (!"ACTIVE".equalsIgnoreCase(existingOrder.getStatus())) {
                        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Order cannot be completed");
                    }
                    existingOrder.setStatus("COMPLETED");
                }
            } else {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported order status");
            }
        }

        orderRepository.save(existingOrder);
        return existingOrder;
    }

    private void saveOutbox(String orderId, String topic, String type, Object event) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            outboxEventRepository.save(new OutboxEvent(orderId, topic, type, payload));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize " + type, exception);
        }
    }

    public List<CartItems> getCartItems(String userId) {
        return cartItemsRepository.findByUserId(userId);
    }

    public List<OrderItems> getOrderItemsByOrderId(Long orderId) {
        return orderItemsRepository.findByOrderId(orderId);
    }

    public void removeFromCart(OrderItemRequest orderItemRequest, String userId) {
        List<CartItems> existingItems = cartItemsRepository.findByUserIdAndProductId(userId, orderItemRequest.getProductId());
        if (existingItems.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Item not found in cart");
        }
        CartItems cartItem = existingItems.get(0);
        if (cartItem.getQuantity() <= orderItemRequest.getQuantity()) {
            cartItemsRepository.delete(cartItem);
        } else {
            cartItem.setQuantity(cartItem.getQuantity() - orderItemRequest.getQuantity());
            cartItemsRepository.save(cartItem);
        }
    }
}
