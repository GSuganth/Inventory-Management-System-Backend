package com.stockflow.category.dto;

import java.time.Instant;
import java.util.UUID;

public record CategoryResponse(
        UUID id,
        UUID parentId,
        String parentName,
        String name,
        String description,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
}
