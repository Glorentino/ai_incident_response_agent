package com.incidentresponse.simulator.payments;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.simulator.payments.dto.PaymentResponse;
import com.incidentresponse.simulator.shared.NotFoundException;
@Service 
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;

    public PaymentService(
        PaymentRepository paymentRepository,
        PaymentProvider paymentProvider
    ) {
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
    }

    @Transactional(readOnly= true)
    public PaymentResponse getByOrderId(UUID orderId) {
        Payment payment = paymentRepository.findByOrderId(orderId)
            .orElseThrow(() -> new NotFoundException("Payment not found: " + orderId));
        return PaymentResponse.from(payment);
    }

    public Payment charge(UUID orderId, long amountCents) {
        long startedAt = System.nanoTime();
        boolean approved = paymentProvider.charge(orderId, amountCents);
        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);

        PaymentStatus status = approved ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
        Payment payment = paymentRepository.save(new Payment(orderId, amountCents, status));

        // durationMs covers only the provider call, so a slow provider can be told apart from a slow database
        log.atLevel(approved ? Level.INFO : Level.WARN)
            .addKeyValue("orderId", orderId)
            .addKeyValue("amountCents", amountCents)
            .addKeyValue("status", status)
            .addKeyValue("durationMs", durationMs)
            .log("Payment processed");
        return payment;
    }
}
