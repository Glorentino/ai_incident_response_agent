package com.incidentresponse.simulator.payments;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component 
public class PaymentProvider {
    public boolean charge(UUID orderId, long amountCents) {
        return true; // always approves, for now
    }
}
