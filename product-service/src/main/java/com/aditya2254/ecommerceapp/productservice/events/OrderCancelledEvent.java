package com.aditya2254.ecommerceapp.productservice.events;

public class OrderCancelledEvent {
    public String orderId;
    public String reason;
    public String version = "v1";

    public OrderCancelledEvent() {
    }
}
