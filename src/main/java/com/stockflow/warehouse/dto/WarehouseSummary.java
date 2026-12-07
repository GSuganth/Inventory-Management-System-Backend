package com.stockflow.warehouse.dto;

import java.util.UUID;

public record WarehouseSummary(
        UUID id,
        String code,
        String name,
        boolean isDefault
) {
}
