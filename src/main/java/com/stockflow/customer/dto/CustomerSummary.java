package com.stockflow.customer.dto;

import java.util.UUID;

public record CustomerSummary(
        UUID id,
        String name
) {
}
