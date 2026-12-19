package com.incidentresponse.simulator.orders.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.simulator.orders.Order;
import com.incidentresponse.simulator.orders.OrderStatus;

public class OrderResponse {
    private UUID id;
    private String sku;
    private int quantity;
    private long totalCents;
    private OrderStatus status;
    private Instant createdAt;

    public OrderResponse(
        UUID id,
        String sku,
        int quantity,
        long totalCents,
        OrderStatus status,
        Instant createdAt
    ) {
        this.id = id;
        this.sku = sku;
        this.quantity = quantity;
        this.totalCents = totalCents;
        this.status = status;
        this.createdAt = createdAt;
    }

    public static OrderResponse from(Order order) {
        return new OrderResponse(
            order.getId(),
            order.getSku(),
            order.getQuantity(),
            order.getTotalCents(),
            order.getStatus(),
            order.getCreatedAt()    
        );
    }

    public UUID getId() {return id;}
    public String getSku() { return sku; }
    public int getQuantity() { return quantity; }
    public long getTotalCents() { return totalCents; }
    public OrderStatus getStatus() { return status; }
    public Instant getCreatedAt() {return createdAt;}
}
