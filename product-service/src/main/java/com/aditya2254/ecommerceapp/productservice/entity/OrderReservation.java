package com.aditya2254.ecommerceapp.productservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_reservations")
public class OrderReservation {

    @Id
    @Column(name = "order_id")
    private Long orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus status;

    @Lob
    @Column(name = "items_json", nullable = false)
    private String itemsJson;

    protected OrderReservation() {
    }

    public OrderReservation(Long orderId, ReservationStatus status, String itemsJson) {
        this.orderId = orderId;
        this.status = status;
        this.itemsJson = itemsJson;
    }

    public Long getOrderId() {
        return orderId;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void setStatus(ReservationStatus status) {
        this.status = status;
    }

    public String getItemsJson() {
        return itemsJson;
    }
}
