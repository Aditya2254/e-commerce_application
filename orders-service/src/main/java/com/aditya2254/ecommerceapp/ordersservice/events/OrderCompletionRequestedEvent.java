package com.aditya2254.ecommerceapp.ordersservice.events;

public class OrderCompletionRequestedEvent {
    public String orderId;
    public String version = "v1";

    public OrderCompletionRequestedEvent() {
    }

    public OrderCompletionRequestedEvent(String orderId) {
        this.orderId = orderId;
    }
}
