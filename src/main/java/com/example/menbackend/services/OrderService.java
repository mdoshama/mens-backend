package com.example.menbackend.services;



import com.example.menbackend.dto.*;
import com.example.menbackend.entity.*;
import com.example.menbackend.enums.OrderStatus;
import com.example.menbackend.enums.PaymentStatus;
import com.example.menbackend.exception.ResourceNotFoundException;
import com.example.menbackend.repository.CartRepository;
import com.example.menbackend.repository.OrderRepository;
import com.example.menbackend.repository.PaymentRepository;
import com.example.menbackend.security.AuthUtils;
import com.stripe.Stripe;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.param.PaymentIntentCreateParams;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Random;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final CartRepository cartRepository;
    private final AuthUtils authUtils;

    @Value("${stripe.api.key}")
    private String stripeApiKey;

    // Shipping cost logic
    private static final BigDecimal FREE_SHIPPING_THRESHOLD = new BigDecimal("100.00");
    private static final BigDecimal SHIPPING_COST = new BigDecimal("9.99");

    @Transactional
    public OrderResponse placeOrder(PlaceOrderRequest request) {
        AppUser user = authUtils.getCurrentUser();

        // Get cart
        Cart cart = cartRepository.findByUserId(user.getId())
                .orElseThrow(() -> new RuntimeException("Cart is empty"));

        if (cart.getItems().isEmpty()) {
            throw new RuntimeException("Cannot place order with empty cart");
        }

        // Calculate totals
        BigDecimal subtotal = cart.getItems().stream()
                .map(item -> item.getProduct().getPrice()
                        .multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal shippingCost = subtotal.compareTo(FREE_SHIPPING_THRESHOLD) >= 0
                ? BigDecimal.ZERO : SHIPPING_COST;

        BigDecimal totalAmount = subtotal.add(shippingCost);

        // Build order items from cart
        List<OrderItem> orderItems = cart.getItems().stream()
                .map(cartItem -> {
                    BigDecimal itemSubtotal = cartItem.getProduct().getPrice()
                            .multiply(BigDecimal.valueOf(cartItem.getQuantity()));
                    return OrderItem.builder()
                            .product(cartItem.getProduct())
                            .quantity(cartItem.getQuantity())
                            .selectedSize(cartItem.getSelectedSize())
                            .unitPrice(cartItem.getProduct().getPrice())
                            .subtotal(itemSubtotal)
                            .build();
                }).toList();

        // Create order
        Order order = Order.builder()
                .orderNumber(generateOrderNumber())
                .user(user)
                .status(OrderStatus.PENDING)
                .subtotal(subtotal)
                .shippingCost(shippingCost)
                .totalAmount(totalAmount)
                .shippingFullName(request.getShippingFullName())
                .shippingStreet(request.getShippingStreet())
                .shippingCity(request.getShippingCity())
                .shippingState(request.getShippingState())
                .shippingZipCode(request.getShippingZipCode())
                .shippingCountry(request.getShippingCountry())
                .build();

        // Link order items to order
        orderItems.forEach(item -> item.setOrder(order));
        order.setItems(orderItems);

        orderRepository.save(order);

        // Create Stripe PaymentIntent
        Payment payment = createStripePaymentIntent(order, totalAmount);
        order.setPayment(payment);

        // Clear cart after order placed
        cart.getItems().clear();
        cartRepository.save(cart);

        return toResponse(order);
    }

    private Payment createStripePaymentIntent(Order order, BigDecimal amount) {
        try {
            Stripe.apiKey = stripeApiKey;

            PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                    .setAmount(amount.multiply(new BigDecimal("100")).longValue())
                    .setCurrency("usd")
                    .putMetadata("orderId", order.getId().toString())
                    .putMetadata("orderNumber", order.getOrderNumber())
                    .build();

            PaymentIntent intent = PaymentIntent.create(params);

            Payment payment = Payment.builder()
                    .order(order)
                    .stripePaymentIntentId(intent.getId())
                    .stripeClientSecret(intent.getClientSecret())
                    .status(PaymentStatus.PENDING)
                    .amount(amount)
                    .currency("usd")
                    .build();

            return paymentRepository.save(payment);

        } catch (StripeException e) {
            throw new RuntimeException("Payment initialization failed: "
                    + e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> getMyOrders(int page, int size) {
        AppUser user = authUtils.getCurrentUser();
        Pageable pageable = PageRequest.of(page, size,
                Sort.by("createdAt").descending());
        Page<Order> orders = orderRepository.findByUserId(user.getId(), pageable);
        return toPageResponse(orders);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderById(Long id) {
        AppUser user = authUtils.getCurrentUser();
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found with id: " + id));

        // Customers can only see their own orders
        if (!order.getUser().getId().equals(user.getId())
                && !user.getRole().name().equals("ROLE_ADMIN")) {
            throw new RuntimeException("Access denied");
        }

        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderByNumber(String orderNumber) {
        Order order = orderRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found: " + orderNumber));
        return toResponse(order);
    }

    // Admin — get all orders
    @Transactional(readOnly = true)
    public PageResponse<OrderResponse> getAllOrders(int page, int size,
                                                    OrderStatus status) {
        Pageable pageable = PageRequest.of(page, size,
                Sort.by("createdAt").descending());
        Page<Order> orders = status != null
                ? orderRepository.findByStatus(status, pageable)
                : orderRepository.findAll(pageable);
        return toPageResponse(orders);
    }

    // Admin — update order status
    @Transactional
    public OrderResponse updateOrderStatus(Long id, OrderStatus status) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found with id: " + id));
        order.setStatus(status);
        return toResponse(orderRepository.save(order));
    }

    private String generateOrderNumber() {
        String timestamp = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        int random = new Random().nextInt(9000) + 1000;
        String orderNumber = "ORD-" + timestamp + "-" + random;
        // Ensure uniqueness
        while (orderRepository.existsByOrderNumber(orderNumber)) {
            orderNumber = "ORD-" + timestamp + "-"
                    + (new Random().nextInt(9000) + 1000);
        }
        return orderNumber;
    }

    // Mappers
    public OrderResponse toResponse(Order order) {
        List<OrderItemResponse> itemResponses = order.getItems() != null
                ? order.getItems().stream().map(this::toItemResponse).toList()
                : List.of();

        PaymentResponse paymentResponse = order.getPayment() != null
                ? toPaymentResponse(order.getPayment()) : null;

        return OrderResponse.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .status(order.getStatus().name())
                .items(itemResponses)
                .subtotal(order.getSubtotal())
                .shippingCost(order.getShippingCost())
                .totalAmount(order.getTotalAmount())
                .shippingFullName(order.getShippingFullName())
                .shippingStreet(order.getShippingStreet())
                .shippingCity(order.getShippingCity())
                .shippingState(order.getShippingState())
                .shippingZipCode(order.getShippingZipCode())
                .shippingCountry(order.getShippingCountry())
                .payment(paymentResponse)
                .createdAt(order.getCreatedAt())
                .build();
    }

    private OrderItemResponse toItemResponse(OrderItem item) {
        String imageUrl = (item.getProduct().getImageUrls() != null
                && !item.getProduct().getImageUrls().isEmpty())
                ? item.getProduct().getImageUrls().get(0) : null;

        return OrderItemResponse.builder()
                .id(item.getId())
                .productId(item.getProduct().getId())
                .productName(item.getProduct().getName())
                .productBrand(item.getProduct().getBrand())
                .imageUrl(imageUrl)
                .quantity(item.getQuantity())
                .selectedSize(item.getSelectedSize())
                .unitPrice(item.getUnitPrice())
                .subtotal(item.getSubtotal())
                .build();
    }

    private PaymentResponse toPaymentResponse(Payment payment) {
        return PaymentResponse.builder()
                .id(payment.getId())
                .stripeClientSecret(payment.getStripeClientSecret())
                .stripePaymentIntentId(payment.getStripePaymentIntentId())
                .status(payment.getStatus().name())
                .amount(payment.getAmount())
                .currency(payment.getCurrency())
                .build();
    }

    private PageResponse<OrderResponse> toPageResponse(Page<Order> page) {
        return PageResponse.<OrderResponse>builder()
                .content(page.getContent().stream().map(this::toResponse).toList())
                .pageNumber(page.getNumber())
                .pageSize(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .last(page.isLast())
                .build();
    }
}