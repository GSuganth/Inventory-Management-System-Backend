package com.stockflow.category.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.category.dto.CategoryResponse;
import com.stockflow.category.dto.CategorySummary;
import com.stockflow.category.dto.CreateCategoryRequest;
import com.stockflow.category.dto.UpdateCategoryRequest;
import com.stockflow.category.entity.Category;
import com.stockflow.category.mapper.CategoryMapper;
import com.stockflow.category.repository.CategoryRepository;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> listCategories(
            String search, Boolean active, UUID parentId, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Category> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (parentId != null) {
                predicates.add(cb.equal(root.get("parent").get("id"), parentId));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<CategoryResponse> page = categoryRepository.findAll(spec, pageable).map(categoryMapper::toResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public List<CategorySummary> listActiveCategoryOptions() {
        UUID orgId = TenantContext.requireOrganizationId();
        return categoryRepository.findAllByOrganizationIdAndActiveTrueOrderByNameAsc(orgId)
                .stream()
                .map(categoryMapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponse getCategory(UUID categoryId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Category category = categoryRepository.findByIdAndOrganizationId(categoryId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
        return categoryMapper.toResponse(category);
    }

    @Transactional
    public CategoryResponse createCategory(CreateCategoryRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        String trimmedName = request.name().trim();

        if (categoryRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, trimmedName)) {
            throw new ConflictException("A category with this name already exists");
        }

        Category parent = resolveParent(request.parentId(), orgId, null);

        Category category = new Category();
        category.setOrganizationId(orgId);
        category.setName(trimmedName);
        category.setDescription(normalizeOptional(request.description()));
        category.setParent(parent);
        category.setActive(request.active() == null || request.active());
        category = categoryRepository.save(category);

        auditService.record(
                "CATEGORY_CREATE",
                "CATEGORY",
                category.getId(),
                "Created category " + category.getName(),
                Map.of("name", category.getName())
        );
        return categoryMapper.toResponse(category);
    }

    @Transactional
    public CategoryResponse updateCategory(UUID categoryId, UpdateCategoryRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        Category category = categoryRepository.findByIdAndOrganizationId(categoryId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));

        String trimmedName = request.name().trim();
        if (categoryRepository.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(orgId, trimmedName, categoryId)) {
            throw new ConflictException("A category with this name already exists");
        }

        Category parent = resolveParent(request.parentId(), orgId, categoryId);

        category.setName(trimmedName);
        category.setDescription(normalizeOptional(request.description()));
        category.setParent(parent);
        if (request.active() != null) {
            category.setActive(request.active());
        }
        category = categoryRepository.save(category);

        auditService.record(
                "CATEGORY_UPDATE",
                "CATEGORY",
                category.getId(),
                "Updated category " + category.getName(),
                Map.of("name", category.getName(), "active", category.isActive())
        );
        return categoryMapper.toResponse(category);
    }

    @Transactional
    public void deleteCategory(UUID categoryId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Category category = categoryRepository.findByIdAndOrganizationId(categoryId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));

        String name = category.getName();
        categoryRepository.delete(category);

        auditService.record(
                "CATEGORY_DELETE",
                "CATEGORY",
                categoryId,
                "Deleted category " + name,
                Map.of("name", name)
        );
    }

    private Category resolveParent(UUID parentId, UUID orgId, UUID currentCategoryId) {
        if (parentId == null) {
            return null;
        }
        if (currentCategoryId != null && parentId.equals(currentCategoryId)) {
            throw new BusinessException("A category cannot be its own parent");
        }
        Category parent = categoryRepository.findByIdAndOrganizationId(parentId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Parent category not found"));

        if (currentCategoryId != null) {
            Set<UUID> visited = new HashSet<>();
            visited.add(currentCategoryId);
            Category cursor = parent;
            while (cursor != null) {
                if (!visited.add(cursor.getId())) {
                    throw new BusinessException("Category hierarchy cannot contain circular parent references");
                }
                cursor = cursor.getParent();
            }
        }
        return parent;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
