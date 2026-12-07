package com.stockflow.supplier.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateSupplierRequest(
        @NotBlank(message = "Supplier name is required")
        @Size(min = 2, max = 180, message = "Supplier name must be between 2 and 180 characters")
        String name,

        @Size(max = 120, message = "Contact name must not exceed 120 characters")
        String contactName,

        @Email(message = "Enter a valid email address")
        @Size(max = 255, message = "Email must not exceed 255 characters")
        String email,

        @Size(max = 30, message = "Phone must not exceed 30 characters")
        String phone,

        @Size(max = 2000, message = "Address must not exceed 2000 characters")
        String address,

        @Size(max = 64, message = "Tax ID must not exceed 64 characters")
        String taxId,

        Boolean active
) {
}
