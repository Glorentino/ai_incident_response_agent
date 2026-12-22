package com.shop.orders;

import java.util.Map;

import org.springframework.stereotype.Component;

import com.shop.platform.Release;

@Component 
public class DiscountCalculator {
    private static final String DISCOUNT_RELEASE = "1.4.1";

    private static final Map<String, Integer> DISCOUNT_PERCENT = Map.of(
        "KEYBOARD-01", 10,
        "MOUSE-01", 15
    );

    private final Release release;

    public DiscountCalculator(Release release) {
        this.release = release;
    }

    public long apply(String sku, long totalCents) {
        if (!DISCOUNT_RELEASE.equals(release.current().version())) {
            return totalCents;
        }

        int percent = DISCOUNT_PERCENT.get(sku);
        return totalCents - totalCents * percent / 100;
    }
}
