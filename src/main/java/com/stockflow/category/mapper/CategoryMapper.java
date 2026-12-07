package com.stockflow.category.mapper;

import com.stockflow.category.dto.CategoryResponse;
import com.stockflow.category.dto.CategorySummary;
import com.stockflow.category.entity.Category;
import org.springframework.stereotype.Component;

@Component
public class CategoryMapper {

    public CategoryResponse toResponse(Category category) {
        Category parent = category.getParent();
        return new CategoryResponse(
                category.getId(),
                parent != null ? parent.getId() : null,
                parent != null ? parent.getName() : null,
                category.getName(),
                category.getDescription(),
                category.isActive(),
                category.getCreatedAt(),
                category.getUpdatedAt()
        );
    }

    public CategorySummary toSummary(Category category) {
        return new CategorySummary(category.getId(), category.getName());
    }
}
