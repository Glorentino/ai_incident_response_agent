package com.shop.payments;

import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Component;

import com.shop.scenarios.PaymentOutage;

@Component 
public class PaymentProvider {

    static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final PaymentOutage paymentOutage;

    public PaymentProvider(PaymentOutage paymentOutage) {
        this.paymentOutage = paymentOutage;
    }

    public boolean charge(UUID orderId, long amountCents) {
        if (paymentOutage.isActive()) {
            waitForTimeout();
            throw new PaymentProviderException(
                "Payment provider timed out after " + TIMEOUT.toMillis() + "ms");
        }
        return true; // always approves, for now
    }

    private void waitForTimeout() {
        try {
            Thread.sleep(TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
