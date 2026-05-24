package com.example.menbackend.services;


import com.example.menbackend.entity.Order;
import com.example.menbackend.entity.Payment;
import com.example.menbackend.entity.Product;
import com.example.menbackend.enums.OrderStatus;
import com.example.menbackend.enums.PaymentStatus;
import com.example.menbackend.repository.OrderRepository;
import com.example.menbackend.repository.PaymentRepository;
import com.example.menbackend.repository.ProductRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.net.Webhook;
import com.stripe.model.Event;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class StripeWebhookService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;

    @Transactional
    public void processEvent(String payload, String sigHeader, String secret) {

        Event event;

        // Verify webhook signature
        try {
            event = Webhook.constructEvent(payload, sigHeader, secret);
        } catch (SignatureVerificationException e) {
            log.error("Webhook signature verification failed: {}", e.getMessage());
            throw new RuntimeException("Invalid webhook signature");
        }

        log.info("Processing Stripe event: {}", event.getType());

        // Deserialize the event object
        StripeObject stripeObject = event.getData()
                .getObject();

        switch (event.getType()) {
            case "payment_intent.succeeded" -> {
                PaymentIntent intent = (PaymentIntent) stripeObject;
                handlePaymentSucceeded(intent);
            }
            case "payment_intent.payment_failed" -> {
                PaymentIntent intent = (PaymentIntent) stripeObject;
                handlePaymentFailed(intent);
            }
            default -> log.info("Unhandled event type: {}", event.getType());
        }
    }

    private void handlePaymentSucceeded(PaymentIntent intent) {
        log.info("Payment succeeded for PaymentIntent: {}", intent.getId());

        Optional<Payment> paymentOpt = paymentRepository
                .findByStripePaymentIntentId(intent.getId());

        if (paymentOpt.isEmpty()) {
            log.warn("Payment not found for PaymentIntent: {}", intent.getId());
            return;
        }

        Payment payment = paymentOpt.get();
        payment.setStatus(PaymentStatus.COMPLETED);
        paymentRepository.save(payment);

        // Update order status
        Order order = payment.getOrder();
        order.setStatus(OrderStatus.CONFIRMED);
        orderRepository.save(order);

        // Reduce stock for each ordered product
        order.getItems().forEach(item -> {
            Product product = item.getProduct();
            int newStock = product.getStockQuantity() - item.getQuantity();
            product.setStockQuantity(Math.max(newStock, 0));
            productRepository.save(product);
        });

        log.info("Order {} confirmed after successful payment", order.getOrderNumber());
    }

    private void handlePaymentFailed(PaymentIntent intent) {
        log.info("Payment failed for PaymentIntent: {}", intent.getId());

        Optional<Payment> paymentOpt = paymentRepository
                .findByStripePaymentIntentId(intent.getId());

        if (paymentOpt.isEmpty()) {
            log.warn("Payment not found for PaymentIntent: {}", intent.getId());
            return;
        }

        Payment payment = paymentOpt.get();
        payment.setStatus(PaymentStatus.FAILED);
        paymentRepository.save(payment);

        // Update order status
        Order order = payment.getOrder();
        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);

        log.info("Order {} cancelled after failed payment", order.getOrderNumber());
    }
}