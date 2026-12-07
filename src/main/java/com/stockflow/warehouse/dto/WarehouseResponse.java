package com.stockflow.warehouse.dto;

import java.time.Instant;
import java.util.UUID;

public record WarehouseResponse(
        UUID id,
        String code,
        String name,
        String address,
        boolean isDefault,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
