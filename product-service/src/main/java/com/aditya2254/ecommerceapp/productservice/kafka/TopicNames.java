package com.aditya2254.ecommerceapp.productservice.kafka;

public final class TopicNames {
    private TopicNames() {}
    public static final String ORDERS_CREATED_V1 = "orders.created.v1";
    public static final String INVENTORY_RESERVED_V1 = "inventory.reserved.v1";
    public static final String INVENTORY_REJECTED_V1 = "inventory.rejected.v1";
    public static final String ORDERS_CANCELLED_V1 = "orders.cancelled.v1";
    public static final String ORDERS_COMPLETION_REQUESTED_V1 = "orders.completion-requested.v1";
    public static final String INVENTORY_COMMITTED_V1 = "inventory.committed.v1";
    public static final String INVENTORY_RELEASED_V1 = "inventory.released.v1";
    public static final String ORDERS_COMPLETED_V1 = "orders.completed.v1";
}
