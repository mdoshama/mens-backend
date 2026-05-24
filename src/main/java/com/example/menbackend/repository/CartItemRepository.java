package com.example.menbackend.repository;


import com.example.menbackend.entity.CartItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {
    Optional<CartItem> findByCartIdAndProductIdAndSelectedSize(
            Long cartId, Long productId, String selectedSize);
}