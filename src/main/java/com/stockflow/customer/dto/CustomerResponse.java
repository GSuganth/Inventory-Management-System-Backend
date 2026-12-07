package com.stockflow.customer.dto;

import java.time.Instant;
import java.util.UUID;

public record CustomerResponse(
        UUID id,
        String name,
        String email,
        String phone,
        String billingAddress,
        String shippingAddress,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
