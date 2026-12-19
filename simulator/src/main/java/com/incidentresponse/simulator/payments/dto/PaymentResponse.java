package com.incidentresponse.simulator.payments.dto;

import java.time.Instant;
import java.util.UUID;

import com.incidentresponse.simulator.payments.Payment;
import com.incidentresponse.simulator.payments.PaymentStatus;

public class PaymentResponse {
    private final UUID id;
    private final UUID orderId;
    private final long amountCents;
    private final PaymentStatus status;
    private final Instant createdAt;

    public PaymentResponse(
        UUID id,
        UUID orderId,
        long amountCents,
        PaymentStatus status,
        Instant createdAt
    ) {
        this.id = id;
        this.orderId = orderId;
        this.amountCents = amountCents;
        this.status = status;
        this.createdAt = createdAt;
    }

    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
            payment.getId(),
            payment.getOrderId(),
            payment.getAmountCents(),
            payment.getStatus(),
            payment.getCreatedAt()   
        );
    }

    public UUID getId() {return id;}
    public UUID getOrderId() {return orderId;}
    public long getAmountCents() {return amountCents;}
    public PaymentStatus getStatus() {return status;}
    public Instant getCreatedAt() {return createdAt;}

}
