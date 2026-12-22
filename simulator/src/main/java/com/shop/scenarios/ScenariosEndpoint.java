package com.shop.scenarios;

import com.shop.platform.Release;
import java.sql.SQLException;
import java.util.Map;

import org.springframework.boot.actuate.endpoint.annotation.DeleteOperation;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;
import org.springframework.stereotype.Component;

@Component 
@Endpoint(id = "scenarios")
public class ScenariosEndpoint {
    private final Release release;
    private final ConnectionHog connectionHog;
    private final SlowQueries slowQueries;
    private final PaymentOutage paymentOutage;

    private static final String FAULTY_VERSION = "1.4.1";

    public ScenariosEndpoint(
        ConnectionHog connectionHog,
        SlowQueries slowQueries,
        PaymentOutage paymentOutage, Release release
    ) {
        this.connectionHog = connectionHog;
        this.slowQueries = slowQueries;
        this.paymentOutage = paymentOutage;
        this.release = release;
    }

    @ReadOperation 
    public Map<String, Boolean> active() {
        return Map.of("db-exhaustion", connectionHog.isActive(),
                    "api-latency", slowQueries.isActive(),
                    "payment-outage", paymentOutage.isActive(),
                    "faulty-deployment", !release.isStable()
                );
    }

    @WriteOperation 
    public WebEndpointResponse<Map<String, Boolean>> start(@Selector String name) throws SQLException {
        switch (name) {
            case "db-exhaustion" -> connectionHog.start();
            case "api-latency" -> slowQueries.start();
            case "payment-outage" -> paymentOutage.start();
            case "faulty-deployment" -> release.deploy(FAULTY_VERSION);
            default -> {
                return new WebEndpointResponse<>(404);
            }
        }

        return new WebEndpointResponse<>(active());
    }

    @DeleteOperation 
    public Map<String, Boolean> reset() {
        connectionHog.release();
        slowQueries.release();  
        paymentOutage.release();
        release.rollback();
        return active();
    }
}
