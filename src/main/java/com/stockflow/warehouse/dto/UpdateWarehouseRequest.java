package com.stockflow.warehouse.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateWarehouseRequest(
        @NotBlank(message = "Warehouse code is required")
        @Size(min = 2, max = 32, message = "Warehouse code must be between 2 and 32 characters")
        String code,

        @NotBlank(message = "Warehouse name is required")
        @Size(min = 2, max = 150, message = "Warehouse name must be between 2 and 150 characters")
        String name,

        @Size(max = 2000, message = "Address must not exceed 2000 characters")
        String address,

        Boolean isDefault,

        Boolean active
) {
}
