package com.stockflow.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateProductRequest(
        UUID categoryId,

        @NotBlank(message = "SKU is required")
        @Size(max = 64, message = "SKU must not exceed 64 characters")
        String sku,

        @Size(max = 64, message = "Barcode must not exceed 64 characters")
        String barcode,

        @NotBlank(message = "Product name is required")
        @Size(min = 2, max = 200, message = "Product name must be between 2 and 200 characters")
        String name,

        @Size(max = 4000, message = "Description must not exceed 4000 characters")
        String description,

        @NotBlank(message = "Unit of measure is required")
        @Size(max = 20, message = "Unit of measure must not exceed 20 characters")
        String unitOfMeasure,

        @NotNull(message = "Cost price is required")
        @DecimalMin(value = "0.00", message = "Cost price must be zero or greater")
        BigDecimal costPrice,

        @NotNull(message = "Selling price is required")
        @DecimalMin(value = "0.00", message = "Selling price must be zero or greater")
        BigDecimal sellingPrice,

        @NotNull(message = "Default reorder level is required")
        @Min(value = 0, message = "Default reorder level must be zero or greater")
        Integer defaultReorderLevel,

        Boolean active
) {
}
