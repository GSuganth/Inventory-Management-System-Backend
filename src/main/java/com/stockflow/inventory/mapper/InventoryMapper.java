package com.stockflow.inventory.mapper;

import com.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.inventory.dto.StockMovementResponse;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.StockMovement;
import com.stockflow.product.entity.Product;
import com.stockflow.user.entity.User;
import com.stockflow.warehouse.entity.Warehouse;
import org.springframework.stereotype.Component;

@Component
public class InventoryMapper {

    public InventoryResponse toResponse(Inventory inventory) {
        Warehouse warehouse = inventory.getWarehouse();
        Product product = inventory.getProduct();
        return new InventoryResponse(
                inventory.getId(),
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getUnitOfMeasure(),
                inventory.getQuantityOnHand(),
                inventory.getQuantityReserved(),
                inventory.getAvailableQuantity(),
                inventory.getReorderLevel(),
                inventory.isLowStock(),
                inventory.getVersion(),
                inventory.getUpdatedAt()
        );
    }

    public StockMovementResponse toMovementResponse(StockMovement movement) {
        Warehouse warehouse = movement.getWarehouse();
        Product product = movement.getProduct();
        User actor = movement.getPerformedBy();
        return new StockMovementResponse(
                movement.getId(),
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                product.getId(),
                product.getSku(),
                product.getName(),
                movement.getMovementType(),
                movement.getQuantityDelta(),
                movement.getQuantityBefore(),
                movement.getQuantityAfter(),
                movement.getReferenceType(),
                movement.getReferenceId(),
                movement.getReason(),
                actor.getId(),
                actor.getEmail(),
                actor.getFullName(),
                movement.getCreatedAt()
        );
    }
}
