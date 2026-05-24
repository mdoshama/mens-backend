package com.example.menbackend.dto;


import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class PaymentResponse {
    private Long id;
    private String stripeClientSecret;
    private String stripePaymentIntentId;
    private String status;
    private BigDecimal amount;
    private String currency;
}