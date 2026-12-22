package com.shop.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface  ProductRepository extends JpaRepository<Product, String>{
    @Modifying
    @Query("update Product p set p.stock = p.stock - :quantity where p.sku = :sku and p.stock >= :quantity")
    int reserveStock(@Param("sku") String sku, @Param("quantity") int quantity);

    @Modifying
    @Query("update Product p set p.stock = p.stock + :quantity where p.sku = :sku")
    int releaseStock(@Param("sku") String sku, @Param("quantity") int quantity);
}
