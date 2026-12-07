package com.stockflow.supplier.dto;

import java.time.Instant;
import java.util.UUID;

public record SupplierResponse(
        UUID id,
        String name,
        String contactName,
        String email,
        String phone,
        String address,
        String taxId,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
