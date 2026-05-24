package com.example.menbackend.dto;


import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class ProductResponse {
    private Long id;
    private String name;
    private String description;
    private BigDecimal price;
    private Integer stockQuantity;
    private String brand;
    private String sku;
    private List<String> sizes;
    private List<String> imageUrls;
    private CategoryResponse category;
    private boolean active;
    private Double averageRating;
    private Integer reviewCount;
    private LocalDateTime createdAt;
}