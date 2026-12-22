package com.shop.scenarios;

import java.time.Duration;

import org.springframework.stereotype.Component;

@Component 
public class SlowQueries {
    private static final Duration DELAY = Duration.ofMillis(1500);
    private volatile boolean active;

    public void start() {
        active = true;
    }

    public void release() {
        active = false;
    }

    public boolean isActive() {
        return active;
    }

    public Duration delay() {
        return DELAY;
    }
}
