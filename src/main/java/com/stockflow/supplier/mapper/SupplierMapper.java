package com.stockflow.supplier.mapper;

import com.stockflow.supplier.dto.SupplierResponse;
import com.stockflow.supplier.dto.SupplierSummary;
import com.stockflow.supplier.entity.Supplier;
import org.springframework.stereotype.Component;

@Component
public class SupplierMapper {

    public SupplierResponse toResponse(Supplier supplier) {
        return new SupplierResponse(
                supplier.getId(),
                supplier.getName(),
                supplier.getContactName(),
                supplier.getEmail(),
                supplier.getPhone(),
                supplier.getAddress(),
                supplier.getTaxId(),
                supplier.isActive(),
                supplier.getCreatedAt(),
                supplier.getUpdatedAt()
        );
    }

    public SupplierSummary toSummary(Supplier supplier) {
        return new SupplierSummary(supplier.getId(), supplier.getName());
    }
}
