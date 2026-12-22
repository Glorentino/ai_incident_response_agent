package com.shop.scenarios;

import org.springframework.stereotype.Component;

@Component 
public class PaymentOutage {
    private volatile boolean active;

    public void start() { active = true; }
    public void release() { active = false; }
    public boolean isActive() { return active; }
}
