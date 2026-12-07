package com.stockflow.warehouse.mapper;

import com.stockflow.warehouse.dto.WarehouseResponse;
import com.stockflow.warehouse.dto.WarehouseSummary;
import com.stockflow.warehouse.entity.Warehouse;
import org.springframework.stereotype.Component;

@Component
public class WarehouseMapper {

    public WarehouseResponse toResponse(Warehouse warehouse) {
        return new WarehouseResponse(
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                warehouse.getAddress(),
                warehouse.isDefault(),
                warehouse.isActive(),
                warehouse.getCreatedAt(),
                warehouse.getUpdatedAt()
        );
    }

    public WarehouseSummary toSummary(Warehouse warehouse) {
        return new WarehouseSummary(
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                warehouse.isDefault()
        );
    }
}
