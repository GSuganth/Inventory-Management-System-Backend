package com.stockflow.supplier.dto;

import java.util.UUID;

public record SupplierSummary(
        UUID id,
        String name
) {
}
