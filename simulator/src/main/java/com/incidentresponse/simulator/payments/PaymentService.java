package com.incidentresponse.simulator.payments;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.incidentresponse.simulator.payments.dto.PaymentResponse;
import com.incidentresponse.simulator.shared.NotFoundException;
@Service 
public class PaymentService {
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
        boolean approved = paymentProvider.charge(orderId, amountCents);
        PaymentStatus status = approved ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
        return paymentRepository.save(new Payment(orderId, amountCents, status));
    }
}
