package com.incidentresponse.api.monitored_services;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MonitoredServiceTest {

    @Test
    void describeDataSources_givesTheModelTheValuesForEachTool() {
        MonitoredService shop = new MonitoredService("shop", Environment.PRODUCTION,
            new Integrations("shop", "shop", "Glorentino/shop-service"));

        assertThat(shop.describeDataSources()).isEqualTo("""
            Service: shop (PRODUCTION)
            - Logs: use service "shop" with the log tools
            - Metrics: use service "shop" with the metrics tools
            - Code: use repository "Glorentino/shop-service" with the GitHub tools""");
    }

    @Test
    void describeDataSources_saysWhatIsNotConfigured() {
        MonitoredService checkout = new MonitoredService("checkout", Environment.STAGING,
            new Integrations("checkout", null, null));

        assertThat(checkout.describeDataSources()).isEqualTo("""
            Service: checkout (STAGING)
            - Logs: use service "checkout" with the log tools
            - Metrics: not configured for this service; don't use those tools
            - Code: not configured for this service; don't use those tools""");
    }

    @Test
    void aServiceWithoutIntegrations_hasNone_neverNull() {
        MonitoredService service = new MonitoredService("billing", Environment.DEVELOPMENT);

        assertThat(service.getIntegrations()).isEqualTo(Integrations.NONE);
    }
}
