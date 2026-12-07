package com.stockflow.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateCustomerRequest(
        @NotBlank(message = "Customer name is required")
        @Size(min = 2, max = 180, message = "Customer name must be between 2 and 180 characters")
        String name,

        @Email(message = "Enter a valid email address")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @Size(max = 30, message = "Phone must not exceed 30 characters")
        String phone,

        @Size(max = 2000, message = "Billing address must not exceed 2000 characters")
        String billingAddress,

        @Size(max = 2000, message = "Shipping address must not exceed 2000 characters")
        String shippingAddress,

        Boolean active
) {
}
