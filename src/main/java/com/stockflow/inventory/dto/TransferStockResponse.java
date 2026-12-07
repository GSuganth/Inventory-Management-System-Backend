package com.stockflow.inventory.dto;

import java.util.UUID;

public record TransferStockResponse(
        UUID transferId,
        InventoryResponse sourceInventory,
        InventoryResponse destinationInventory
) {
}
