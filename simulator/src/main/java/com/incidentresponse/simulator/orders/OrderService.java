package com.incidentresponse.simulator.orders;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.incidentresponse.simulator.inventory.Product;
import com.incidentresponse.simulator.inventory.ProductRepository;
import com.incidentresponse.simulator.orders.dto.CreateOrderRequest;
import com.incidentresponse.simulator.orders.dto.OrderResponse;
import com.incidentresponse.simulator.payments.Payment;
import com.incidentresponse.simulator.payments.PaymentService;
import com.incidentresponse.simulator.payments.PaymentStatus;
import com.incidentresponse.simulator.shared.ConflictException;
import com.incidentresponse.simulator.shared.NotFoundException;

@Service 
public class OrderService {
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final PaymentService paymentService;
    private final TransactionTemplate transactionTemplate;

    public OrderService(
        OrderRepository orderRepository,
        ProductRepository productRepository,
        PaymentService paymentService,
        TransactionTemplate transactionTemplate
    ) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.paymentService = paymentService;
        this.transactionTemplate = transactionTemplate;
    }

    public OrderResponse placeOrder(CreateOrderRequest request) {
        Order order = transactionTemplate.execute(tx -> reserveStockAndSave(request));

        Payment payment = paymentService.charge(order.getId(), order.getTotalCents());

        order.setStatus(payment.getStatus() == PaymentStatus.SUCCEEDED
            ? OrderStatus.PAID
            : OrderStatus.PAYMENT_FAILED);
        return OrderResponse.from(orderRepository.save(order));
    }

    private Order reserveStockAndSave(CreateOrderRequest request) {
        Product product = productRepository.findById(request.getSku())
            .orElseThrow(() -> new NotFoundException("Product not found: " + request.getSku()));

        int updated = productRepository.reserveStock(request.getSku(), request.getQuantity());
        if (updated == 0) {
            throw new ConflictException("Not enough stock: " + request.getSku());
        }

        long totalCents = product.getPriceCents() * request.getQuantity();
        return orderRepository.save(new Order(request.getSku(), request.getQuantity(), totalCents));
    }
}
