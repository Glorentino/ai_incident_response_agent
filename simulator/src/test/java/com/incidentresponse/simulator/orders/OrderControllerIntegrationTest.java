package com.incidentresponse.simulator.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.incidentresponse.simulator.TestcontainersConfiguration;
import com.incidentresponse.simulator.inventory.Product;
import com.incidentresponse.simulator.inventory.ProductRepository;
import com.incidentresponse.simulator.payments.PaymentProvider;
import com.jayway.jsonpath.JsonPath;

/** Exercises the order flow end to end: HTTP -> stock -> payment -> real Postgres started by Testcontainers. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OrderControllerIntegrationTest {

    private static final long PRICE_CENTS = 1_500;
    private static final int STARTING_STOCK = 5;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    // Behaves like the real provider unless a test changes it. Spring resets it after each test.
    @MockitoSpyBean
    private PaymentProvider paymentProvider;

    private String sku;

    @BeforeEach
    void createProduct() {
        // Each test gets its own product, so one test's orders can't change another test's stock.
        sku = "TEST-" + UUID.randomUUID();
        productRepository.save(new Product(sku, "Test product", PRICE_CENTS, STARTING_STOCK));
    }

    @Test
    void placeOrder_returns201AndReducesStock() throws Exception {
        placeOrder(sku, 2)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id", notNullValue()))
            .andExpect(jsonPath("$.sku").value(sku))
            .andExpect(jsonPath("$.quantity").value(2))
            .andExpect(jsonPath("$.totalCents").value(2 * PRICE_CENTS))
            .andExpect(jsonPath("$.status").value("PAID"))
            .andExpect(jsonPath("$.createdAt", notNullValue()));

        expectStock(STARTING_STOCK - 2);
    }

    @Test
    void placeOrder_savesSuccessfulPayment() throws Exception {
        String orderId = orderId(placeOrder(sku, 3).andExpect(status().isCreated()));

        mockMvc.perform(get("/api/payments/{orderId}", orderId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.orderId").value(orderId))
            .andExpect(jsonPath("$.amountCents").value(3 * PRICE_CENTS))
            .andExpect(jsonPath("$.status").value("SUCCEEDED"));
    }

    @Test
    void placeOrder_paymentDeclined_marksOrderAndPaymentFailed() throws Exception {
        doReturn(false).when(paymentProvider).charge(any(), anyLong());

        String orderId = orderId(placeOrder(sku, 1)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PAYMENT_FAILED")));

        mockMvc.perform(get("/api/payments/{orderId}", orderId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("FAILED"));
    }

    @Test
    void placeOrder_unknownProduct_returns404() throws Exception {
        placeOrder("NOPE", 1)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.detail").value("Product not found: NOPE"));
    }

    @Test
    void placeOrder_notEnoughStock_returns409AndChargesNothing() throws Exception {
        placeOrder(sku, STARTING_STOCK + 1)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.detail").value("Not enough stock: " + sku));

        expectStock(STARTING_STOCK);
        verify(paymentProvider, never()).charge(any(), anyLong());
    }

    @Test
    void placeOrder_invalidQuantity_returns400() throws Exception {
        placeOrder(sku, 0).andExpect(status().isBadRequest());
        placeOrder(sku, -5).andExpect(status().isBadRequest());

        expectStock(STARTING_STOCK);
    }

    @Test
    void placeOrder_simultaneousOrders_neverOversell() throws Exception {
        int requests = STARTING_STOCK * 2;
        CyclicBarrier startTogether = new CyclicBarrier(requests);
        Callable<Integer> request = () -> {
            startTogether.await(10, TimeUnit.SECONDS);
            return placeOrder(sku, 1).andReturn().getResponse().getStatus();
        };

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
            for (Future<Integer> result : pool.invokeAll(Collections.nCopies(requests, request))) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsOnly(201, 409);
        assertThat(Collections.frequency(statuses, 201)).isEqualTo(STARTING_STOCK);
        expectStock(0);
    }

    /**
     * Guards the design of OrderService: inside a transaction, a slow provider would hold a database
     * connection, and a payment outage would look like connection exhaustion.
     */
    @Test
    void placeOrder_chargesPaymentOutsideTransaction() throws Exception {
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        doAnswer(call -> {
            inTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return true;
        }).when(paymentProvider).charge(any(), anyLong());

        placeOrder(sku, 1).andExpect(status().isCreated());

        assertThat(inTransaction).isFalse();
    }

    private ResultActions placeOrder(String sku, int quantity) throws Exception {
        return mockMvc.perform(post("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                { "sku": "%s", "quantity": %d }
                """.formatted(sku, quantity)));
    }

    private void expectStock(int expected) throws Exception {
        mockMvc.perform(get("/api/inventory/{sku}", sku))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stock").value(expected));
    }

    private static String orderId(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
