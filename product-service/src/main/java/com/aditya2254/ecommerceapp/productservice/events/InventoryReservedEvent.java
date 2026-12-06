package com.aditya2254.ecommerceapp.productservice.events;

import java.util.List;

public class InventoryReservedEvent {
    public static class Item {
        public Long productId;
        public Integer quantity;
        public Item() {}
        public Item(Long productId, Integer quantity) {
            this.productId = productId;
            this.quantity = quantity;
        }
    }

    public String orderId;
    public List<Item> items;
    public String version = "v1";

    public InventoryReservedEvent() {}

    public InventoryReservedEvent(String orderId) {
        this.orderId = orderId;
    }
}
