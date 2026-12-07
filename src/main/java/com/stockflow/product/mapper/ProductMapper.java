package com.stockflow.product.mapper;

import com.stockflow.category.entity.Category;
import com.stockflow.product.dto.ProductResponse;
import com.stockflow.product.entity.Product;
import org.springframework.stereotype.Component;

@Component
public class ProductMapper {

    public ProductResponse toResponse(Product product) {
        Category category = product.getCategory();
        return new ProductResponse(
                product.getId(),
                category != null ? category.getId() : null,
                category != null ? category.getName() : null,
                product.getSku(),
                product.getBarcode(),
                product.getName(),
                product.getDescription(),
                product.getUnitOfMeasure(),
                product.getCostPrice(),
                product.getSellingPrice(),
                product.getDefaultReorderLevel(),
                product.isActive(),
                product.getVersion(),
                product.getCreatedAt(),
                product.getUpdatedAt()
        );
    }
}
