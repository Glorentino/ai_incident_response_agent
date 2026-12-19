package com.incidentresponse.simulator.payments;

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
@Table(name = "payments")
public class Payment {
    
    @Id 
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PaymentStatus status;

    @CreationTimestamp 
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Payment() {}

    public Payment(
        UUID orderId,
        long amountCents,
        PaymentStatus status
    ) {
        this.orderId = orderId;
        this.amountCents = amountCents;
        this.status = status;
    }

    public UUID getId() {return id;}
    public UUID getOrderId() {return orderId;}
    public long getAmountCents() {return amountCents;}
    public PaymentStatus getStatus() {return status;}
    public Instant getCreatedAt() {return createdAt;}

    public void setAmountCents(long amountCents) {this.amountCents = amountCents;}
    public void setStatus(PaymentStatus status) {this.status = status;}
    
}
