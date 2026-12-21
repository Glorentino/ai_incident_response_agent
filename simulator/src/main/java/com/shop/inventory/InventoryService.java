package com.shop.inventory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shop.inventory.dto.ProductResponse;
import com.shop.shared.NotFoundException;

@Service 
public class InventoryService {
    private final ProductRepository productRepository;

    public InventoryService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public ProductResponse getBySku(String sku) {
        Product product = productRepository.findById(sku)
            .orElseThrow(() -> new NotFoundException("Product not found: " + sku));
        return ProductResponse.from(product);
    }
}
