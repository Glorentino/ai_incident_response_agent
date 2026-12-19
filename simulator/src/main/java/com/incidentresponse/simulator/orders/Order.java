package com.incidentresponse.simulator.orders;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "orders")
public class Order {
    
    @Id 
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "sku", nullable = false)
    private String sku;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "total_cents", nullable = false)
    private long totalCents;   

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status;

    @CreationTimestamp 
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Order() {}

    public Order(
        String sku,
        int quantity,
        long totalCents
    ) {
        this.sku = sku;
        this.quantity = quantity;
        this.totalCents = totalCents;
        this.status = OrderStatus.PENDING;
    }

    public UUID getId() {return id;}
    public String getSku() { return sku; }
    public int getQuantity() { return quantity; }
    public long getTotalCents() { return totalCents; }
    public OrderStatus getStatus() { return status; }
    public Instant getCreatedAt() {return createdAt;}

    public void setStatus(OrderStatus status) { this.status = status; }
}
