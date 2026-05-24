package com.example.menbackend.services;


import com.example.menbackend.dto.CartItemRequest;
import com.example.menbackend.dto.CartItemResponse;
import com.example.menbackend.dto.CartResponse;
import com.example.menbackend.dto.UpdateCartItemRequest;
import com.example.menbackend.entity.AppUser;
import com.example.menbackend.entity.Cart;
import com.example.menbackend.entity.CartItem;
import com.example.menbackend.entity.Product;
import com.example.menbackend.exception.ResourceNotFoundException;
import com.example.menbackend.repository.CartItemRepository;
import com.example.menbackend.repository.CartRepository;
import com.example.menbackend.repository.ProductRepository;
import com.example.menbackend.security.AuthUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final AuthUtils authUtils;
    private CartItemRequest request;

    // Get or create cart for current user
    private Cart getOrCreateCart(AppUser user) {
        return cartRepository.findByUserId(user.getId())
                .orElseGet(() -> {
                    Cart newCart = Cart.builder()
                            .user(user)
                            .items(new ArrayList<>())
                            .build();
                    return cartRepository.save(newCart);
                });
    }

    @Transactional(readOnly = true)
    public CartResponse getCart() {
        AppUser user = authUtils.getCurrentUser();
        Cart cart = getOrCreateCart(user);
        return toResponse(cart);
    }

    @Transactional
    public CartResponse addItem(CartItemRequest request) {
        this.request = request;
        AppUser user = authUtils.getCurrentUser();
        Cart cart = getOrCreateCart(user);

        Product product = productRepository.findById(request.getProductId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Product not found with id: " + request.getProductId()));

        if (!product.isActive()) {
            throw new RuntimeException("Product is no longer available");
        }

        if (product.getStockQuantity() < request.getQuantity()) {
            throw new RuntimeException("Insufficient stock. Available: "
                    + product.getStockQuantity());
        }

        // Check if same product + size already in cart
        Optional<CartItem> existingItem = cartItemRepository
                .findByCartIdAndProductIdAndSelectedSize(
                        cart.getId(),
                        request.getProductId(),
                        request.getSelectedSize());

        if (existingItem.isPresent()) {
            // Update quantity
            CartItem item = existingItem.get();
            int newQty = item.getQuantity() + request.getQuantity();
            if (newQty > product.getStockQuantity()) {
                throw new RuntimeException("Insufficient stock. Available: "
                        + product.getStockQuantity());
            }
            item.setQuantity(newQty);
            cartItemRepository.save(item);
        } else {
            // Add new item
            CartItem newItem = CartItem.builder()
                    .cart(cart)
                    .product(product)
                    .quantity(request.getQuantity())
                    .selectedSize(request.getSelectedSize())
                    .build();
            cart.getItems().add(newItem);
            cartItemRepository.save(newItem);
        }

        return toResponse(cartRepository.findById(cart.getId()).get());
    }

    @Transactional
    public CartResponse updateItem(Long cartItemId, UpdateCartItemRequest request) {
        AppUser user = authUtils.getCurrentUser();
        Cart cart = getOrCreateCart(user);

        CartItem item = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Cart item not found with id: " + cartItemId));

        // Verify item belongs to current user's cart
        if (!item.getCart().getId().equals(cart.getId())) {
            throw new RuntimeException("Cart item does not belong to current user");
        }

        if (request.getQuantity() > item.getProduct().getStockQuantity()) {
            throw new RuntimeException("Insufficient stock. Available: "
                    + item.getProduct().getStockQuantity());
        }

        item.setQuantity(request.getQuantity());
        cartItemRepository.save(item);

        return toResponse(cartRepository.findById(cart.getId()).get());
    }

    @Transactional
    public CartResponse removeItem(Long cartItemId) {
        AppUser user = authUtils.getCurrentUser();
        Cart cart = getOrCreateCart(user);

        CartItem item = cartItemRepository.findById(cartItemId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Cart item not found with id: " + cartItemId));

        if (!item.getCart().getId().equals(cart.getId())) {
            throw new RuntimeException("Cart item does not belong to current user");
        }

        cart.getItems().remove(item);
        cartItemRepository.delete(item);

        return toResponse(cartRepository.findById(cart.getId()).get());
    }

    @Transactional
    public void clearCart() {
        AppUser user = authUtils.getCurrentUser();
        Cart cart = getOrCreateCart(user);
        cart.getItems().clear();
        cartRepository.save(cart);
    }

    // Mappers
    private CartResponse toResponse(Cart cart) {
        List<CartItemResponse> itemResponses = cart.getItems()
                .stream()
                .map(this::toItemResponse)
                .toList();

        BigDecimal totalPrice = itemResponses.stream()
                .map(CartItemResponse::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int totalItems = cart.getItems().stream()
                .mapToInt(CartItem::getQuantity)
                .sum();

        return CartResponse.builder()
                .id(cart.getId())
                .items(itemResponses)
                .totalItems(totalItems)
                .totalPrice(totalPrice)
                .build();
    }

    private CartItemResponse toItemResponse(CartItem item) {
        Product product = item.getProduct();
        BigDecimal subtotal = product.getPrice()
                .multiply(BigDecimal.valueOf(item.getQuantity()));

        String imageUrl = (product.getImageUrls() != null
                && !product.getImageUrls().isEmpty())
                ? product.getImageUrls().get(0) : null;

        return CartItemResponse.builder()
                .id(item.getId())
                .productId(product.getId())
                .productName(product.getName())
                .productBrand(product.getBrand())
                .imageUrl(imageUrl)
                .unitPrice(product.getPrice())
                .quantity(item.getQuantity())
                .selectedSize(item.getSelectedSize())
                .subtotal(subtotal)
                .build();
    }
}