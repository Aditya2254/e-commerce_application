package com.aditya2254.ecommerceapp.productservice.events;

public class OrderCompletionRequestedEvent {
    public String orderId;
    public String version = "v1";

    public OrderCompletionRequestedEvent() {
    }
}
