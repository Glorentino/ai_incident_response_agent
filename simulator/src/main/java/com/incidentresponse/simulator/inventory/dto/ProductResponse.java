package com.incidentresponse.simulator.inventory.dto;

import com.incidentresponse.simulator.inventory.Product;

public class ProductResponse {
    
    private final String sku;
    private final String name;
    private final long priceCents;
    private final int stock;


    public ProductResponse(
        String sku, 
        String name, 
        long priceCents, 
        int stock
    ) {
        this.sku = sku;
        this.name = name;
        this.priceCents = priceCents;
        this.stock = stock;
    }

    public static ProductResponse from(Product product) {
        return new ProductResponse(
            product.getSku(),
            product.getName(),
            product.getPriceCents(),
            product.getStock()
        );
    }
    
    public String getSku() { return sku; }
    public String getName() { return name; }
    public long getPriceCents() { return priceCents; }
    public int getStock() { return stock; }
}
