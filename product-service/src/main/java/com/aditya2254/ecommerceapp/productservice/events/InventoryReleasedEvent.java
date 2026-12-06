package com.aditya2254.ecommerceapp.productservice.events;

public class InventoryReleasedEvent {
    public String orderId;
    public String version = "v1";

    public InventoryReleasedEvent() {
    }

    public InventoryReleasedEvent(String orderId) {
        this.orderId = orderId;
    }
}
