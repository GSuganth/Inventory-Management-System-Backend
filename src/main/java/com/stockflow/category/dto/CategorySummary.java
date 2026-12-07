package com.stockflow.category.dto;

import java.util.UUID;

public record CategorySummary(
        UUID id,
        String name
) {
}
