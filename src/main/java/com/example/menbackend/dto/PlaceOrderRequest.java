package com.example.menbackend.dto;


import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class PlaceOrderRequest {

    @NotBlank(message = "Full name is required")
    private String shippingFullName;

    @NotBlank(message = "Street address is required")
    private String shippingStreet;

    @NotBlank(message = "City is required")
    private String shippingCity;

    @NotBlank(message = "State is required")
    private String shippingState;

    @NotBlank(message = "Zip code is required")
    private String shippingZipCode;

    @NotBlank(message = "Country is required")
    private String shippingCountry;
}
