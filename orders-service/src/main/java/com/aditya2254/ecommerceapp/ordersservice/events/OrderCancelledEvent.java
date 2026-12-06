package com.aditya2254.ecommerceapp.ordersservice.events;

public class OrderCancelledEvent {
    public String orderId;
    public String reason;
    public String version = "v1";

    public OrderCancelledEvent() {}

    public OrderCancelledEvent(String orderId, String reason) {
        this.orderId = orderId;
        this.reason = reason;
    }
}
