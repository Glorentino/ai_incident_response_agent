package com.shop.payments;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shop.payments.dto.PaymentResponse;
import com.shop.shared.NotFoundException;

import io.micrometer.core.instrument.MeterRegistry;

@Service 
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;
    private final MeterRegistry meterRegistry;

    public PaymentService(
        PaymentRepository paymentRepository,
        PaymentProvider paymentProvider,
        MeterRegistry meterRegistry
    ) {
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
        this.meterRegistry = meterRegistry;
    }

    @Transactional(readOnly= true)
    public PaymentResponse getByOrderId(UUID orderId) {
        Payment payment = paymentRepository.findByOrderId(orderId)
            .orElseThrow(() -> new NotFoundException("Payment not found: " + orderId));
        return PaymentResponse.from(payment);
    }

    public Payment charge(UUID orderId, long amountCents) {
        long startedAt = System.nanoTime();
        boolean approved;
        try {
            approved = paymentProvider.charge(orderId, amountCents);
        } catch (PaymentProviderException e) {
            long durationMs = elapsedMs(startedAt);
            meterRegistry.timer("payment.provider", "status", "ERROR")
                .record(Duration.ofMillis(durationMs));
            log.atError()
                .addKeyValue("orderId", orderId)
                .addKeyValue("amountCents", amountCents)
                .addKeyValue("durationMs", durationMs)
                .addKeyValue("error", e.getMessage())
                .log("Payment provider error");
            throw e;
        }
        long durationMs = elapsedMs(startedAt);

        PaymentStatus status = approved ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
        Payment payment = paymentRepository.save(new Payment(orderId, amountCents, status));
        meterRegistry.timer("payment.provider", "status", status.name())
            .record(Duration.ofMillis(durationMs));
        // durationMs covers only the provider call, so a slow provider can be told apart from a slow database
        log.atLevel(approved ? Level.INFO : Level.WARN)
            .addKeyValue("orderId", orderId)
            .addKeyValue("amountCents", amountCents)
            .addKeyValue("status", status)
            .addKeyValue("durationMs", durationMs)
            .log("Payment processed");
        return payment;
    }

    private static long elapsedMs(long startedAt) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
    }
}
