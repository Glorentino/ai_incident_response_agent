package com.shop.scenarios;

import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

@Aspect 
@Component 
public class SlowQueryAspect {
    
    private final SlowQueries slowQueries;

    public SlowQueryAspect(SlowQueries slowQueries) {
        this.slowQueries = slowQueries;
    }

    @Before("execution(* com.shop.inventory.ProductRepository.*(..))")
    public void slowDown() throws InterruptedException {
        if (slowQueries.isActive()) {
            Thread.sleep(slowQueries.delay());
        }
    }
}
