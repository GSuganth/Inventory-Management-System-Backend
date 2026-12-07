package com.stockflow.product.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.category.entity.Category;
import com.stockflow.category.repository.CategoryRepository;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.product.dto.CreateProductRequest;
import com.stockflow.product.dto.ProductResponse;
import com.stockflow.product.dto.UpdateProductRequest;
import com.stockflow.product.entity.Product;
import com.stockflow.product.mapper.ProductMapper;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.security.TenantContext;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductMapper productMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> listProducts(
            String search, UUID categoryId, Boolean active, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (categoryId != null) {
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("sku")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("barcode"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<ProductResponse> page = productRepository.findAll(spec, pageable).map(productMapper::toResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(UUID productId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Product product = productRepository.findByIdAndOrganizationId(productId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        return productMapper.toResponse(product);
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        String trimmedSku = request.sku().trim();

        if (productRepository.existsByOrganizationIdAndSkuIgnoreCase(orgId, trimmedSku)) {
            throw new ConflictException("A product with SKU '" + trimmedSku + "' already exists in this organization");
        }

        Category category = resolveCategory(request.categoryId(), orgId);

        Product product = new Product();
        product.setOrganizationId(orgId);
        product.setCategory(category);
        product.setSku(trimmedSku);
        product.setBarcode(normalizeOptional(request.barcode()));
        product.setName(request.name().trim());
        product.setDescription(normalizeOptional(request.description()));
        product.setUnitOfMeasure(request.unitOfMeasure().trim().toUpperCase(Locale.ROOT));
        product.setCostPrice(request.costPrice());
        product.setSellingPrice(request.sellingPrice());
        product.setDefaultReorderLevel(request.defaultReorderLevel());
        product.setActive(request.active() == null || request.active());
        product = productRepository.save(product);

        auditService.record(
                "PRODUCT_CREATE",
                "PRODUCT",
                product.getId(),
                "Created product " + product.getName() + " (" + product.getSku() + ")",
                Map.of("sku", product.getSku(), "name", product.getName())
        );
        return productMapper.toResponse(product);
    }

    @Transactional
    public ProductResponse updateProduct(UUID productId, UpdateProductRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        Product product = productRepository.findByIdAndOrganizationId(productId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        String trimmedSku = request.sku().trim();
        if (productRepository.existsByOrganizationIdAndSkuIgnoreCaseAndIdNot(orgId, trimmedSku, productId)) {
            throw new ConflictException("A product with SKU '" + trimmedSku + "' already exists in this organization");
        }

        Category category = resolveCategory(request.categoryId(), orgId);

        product.setCategory(category);
        product.setSku(trimmedSku);
        product.setBarcode(normalizeOptional(request.barcode()));
        product.setName(request.name().trim());
        product.setDescription(normalizeOptional(request.description()));
        product.setUnitOfMeasure(request.unitOfMeasure().trim().toUpperCase(Locale.ROOT));
        product.setCostPrice(request.costPrice());
        product.setSellingPrice(request.sellingPrice());
        product.setDefaultReorderLevel(request.defaultReorderLevel());
        if (request.active() != null) {
            product.setActive(request.active());
        }
        product = productRepository.save(product);

        auditService.record(
                "PRODUCT_UPDATE",
                "PRODUCT",
                product.getId(),
                "Updated product " + product.getName() + " (" + product.getSku() + ")",
                Map.of("sku", product.getSku(), "name", product.getName(), "active", product.isActive())
        );
        return productMapper.toResponse(product);
    }

    @Transactional
    public void deleteProduct(UUID productId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Product product = productRepository.findByIdAndOrganizationId(productId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));

        String sku = product.getSku();
        String name = product.getName();
        productRepository.delete(product);

        auditService.record(
                "PRODUCT_DELETE",
                "PRODUCT",
                productId,
                "Deleted product " + name + " (" + sku + ")",
                Map.of("sku", sku, "name", name)
        );
    }

    private Category resolveCategory(UUID categoryId, UUID orgId) {
        if (categoryId == null) {
            return null;
        }
        return categoryRepository.findByIdAndOrganizationId(categoryId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
