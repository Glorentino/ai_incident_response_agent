package com.shop.orders;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.shop.inventory.Product;
import com.shop.inventory.ProductRepository;
import com.shop.orders.dto.CreateOrderRequest;
import com.shop.orders.dto.OrderResponse;
import com.shop.payments.Payment;
import com.shop.payments.PaymentProviderException;
import com.shop.payments.PaymentService;
import com.shop.payments.PaymentStatus;
import com.shop.shared.ConflictException;
import com.shop.shared.NotFoundException;

import io.micrometer.core.instrument.MeterRegistry;

@Service 
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final PaymentService paymentService;
    private final TransactionTemplate transactionTemplate;
    private final MeterRegistry meterRegistry;
    private final DiscountCalculator discountCalculator;

    public OrderService(
        OrderRepository orderRepository,
        ProductRepository productRepository,
        PaymentService paymentService,
        TransactionTemplate transactionTemplate,
        MeterRegistry meterRegistry,
        DiscountCalculator discountCalculator
    ) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.paymentService = paymentService;
        this.transactionTemplate = transactionTemplate;
        this.meterRegistry = meterRegistry;
        this.discountCalculator = discountCalculator;
    }

    // Deliberately not @Transactional: don't hold a connection while the payment is processed
    public OrderResponse placeOrder(CreateOrderRequest request) {
        Order order = transactionTemplate.execute(tx -> reserveStockAndSave(request));

        Payment payment;
        try {
            payment = paymentService.charge(order.getId(), order.getTotalCents());
        } catch (PaymentProviderException e) {
            // Compensation: the stock reservation already committed, so undo it explicitly
            transactionTemplate.executeWithoutResult(tx -> {
                productRepository.releaseStock(order.getSku(), order.getQuantity());
                order.setStatus(OrderStatus.PAYMENT_FAILED);
                orderRepository.save(order);
            });
            log.atWarn()
                .addKeyValue("orderId", order.getId())
                .addKeyValue("sku", order.getSku())
                .addKeyValue("reason", e.getMessage())
                .log("Order payment failed");
            meterRegistry.counter("orders.placed", "status", OrderStatus.PAYMENT_FAILED.name()).increment();
            throw e;
        }

        order.setStatus(payment.getStatus() == PaymentStatus.SUCCEEDED
            ? OrderStatus.PAID
            : OrderStatus.PAYMENT_FAILED);
        Order saved = orderRepository.save(order);

        if (saved.getStatus() == OrderStatus.PAID) {
            log.atInfo()
                .addKeyValue("orderId", saved.getId())
                .addKeyValue("sku", saved.getSku())
                .addKeyValue("quantity", saved.getQuantity())
                .addKeyValue("totalCents", saved.getTotalCents())
                .log("Order placed");
        } else {
            log.atWarn()
                .addKeyValue("orderId", saved.getId())
                .addKeyValue("sku", saved.getSku())
                .log("Order payment failed");
        }
        meterRegistry.counter("orders.placed", "status", saved.getStatus().name()).increment();
        return OrderResponse.from(saved);
    }

    private Order reserveStockAndSave(CreateOrderRequest request) {
        Product product = productRepository.findById(request.getSku())
            .orElseThrow(() -> new NotFoundException("Product not found: " + request.getSku()));

        int updated = productRepository.reserveStock(request.getSku(), request.getQuantity());
        if (updated == 0) {
            log.atWarn()
                .addKeyValue("sku", request.getSku())
                .addKeyValue("requested", request.getQuantity())
                .addKeyValue("available", product.getStock())
                .log("Not enough stock");
            throw new ConflictException("Not enough stock: " + request.getSku());
        }

        long totalCents = discountCalculator.apply(
            request.getSku(), product.getPriceCents() * request.getQuantity());
        return orderRepository.save(new Order(request.getSku(), request.getQuantity(), totalCents));
    }
}
