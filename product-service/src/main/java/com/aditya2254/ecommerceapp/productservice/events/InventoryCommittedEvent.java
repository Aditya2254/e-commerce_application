package com.aditya2254.ecommerceapp.productservice.events;

public class InventoryCommittedEvent {
    public String orderId;
    public String version = "v1";

    public InventoryCommittedEvent() {
    }

    public InventoryCommittedEvent(String orderId) {
        this.orderId = orderId;
    }
}
