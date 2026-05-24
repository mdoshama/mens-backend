package com.example.menbackend.dto;



import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class OrderItemResponse {
    private Long id;
    private Long productId;
    private String productName;
    private String productBrand;
    private String imageUrl;
    private Integer quantity;
    private String selectedSize;
    private BigDecimal unitPrice;
    private BigDecimal subtotal;
}
