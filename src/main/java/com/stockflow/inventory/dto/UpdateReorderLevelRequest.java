package com.stockflow.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record UpdateReorderLevelRequest(
        @NotNull(message = "Reorder level is required")
        @Min(value = 0, message = "Reorder level must be zero or greater")
        Integer reorderLevel
) {
}
