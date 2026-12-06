package com.aditya2254.ecommerceapp.productservice.events;

import java.util.List;

public class OrderCreatedEvent {
    public static class Item {
        public Long productId;
        public Integer quantity;
        public Double price;

        public Item() {}
        public Item(Long productId, Integer quantity, Double price) {
            this.productId = productId;
            this.quantity = quantity;
            this.price = price;
        }
    }

    public String orderId;
    public String userId;
    public String shippingAddress;
    public String paymentMethodId;
    public List<Item> items;
    public String version = "v1";

    public OrderCreatedEvent() {}

    public OrderCreatedEvent(String orderId, String userId, String shippingAddress, String paymentMethodId, List<Item> items) {
        this.orderId = orderId;
        this.userId = userId;
        this.shippingAddress = shippingAddress;
        this.paymentMethodId = paymentMethodId;
        this.items = items;
    }
}
