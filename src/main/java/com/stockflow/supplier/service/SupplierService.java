package com.stockflow.supplier.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.security.TenantContext;
import com.stockflow.supplier.dto.CreateSupplierRequest;
import com.stockflow.supplier.dto.SupplierResponse;
import com.stockflow.supplier.dto.SupplierSummary;
import com.stockflow.supplier.dto.UpdateSupplierRequest;
import com.stockflow.supplier.entity.Supplier;
import com.stockflow.supplier.mapper.SupplierMapper;
import com.stockflow.supplier.repository.SupplierRepository;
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
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final SupplierMapper supplierMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<SupplierResponse> listSuppliers(String search, Boolean active, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Supplier> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("contactName"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("email"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("phone"), "")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("taxId"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<SupplierResponse> page = supplierRepository.findAll(spec, pageable).map(supplierMapper::toResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public List<SupplierSummary> listActiveOptions() {
        UUID orgId = TenantContext.requireOrganizationId();
        return supplierRepository.findAllByOrganizationIdAndActiveTrueOrderByNameAsc(orgId)
                .stream()
                .map(supplierMapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public SupplierResponse getSupplier(UUID supplierId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Supplier supplier = supplierRepository.findByIdAndOrganizationId(supplierId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
        return supplierMapper.toResponse(supplier);
    }

    @Transactional
    public SupplierResponse createSupplier(CreateSupplierRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        String trimmedName = request.name().trim();
        String normalizedEmail = normalizeEmail(request.email());

        if (supplierRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, trimmedName)) {
            throw new ConflictException("A supplier with this name already exists in this organization");
        }
        if (normalizedEmail != null && supplierRepository.existsByOrganizationIdAndEmailIgnoreCase(orgId, normalizedEmail)) {
            throw new ConflictException("A supplier with this email already exists in this organization");
        }

        Supplier supplier = new Supplier();
        supplier.setOrganizationId(orgId);
        supplier.setName(trimmedName);
        supplier.setContactName(normalizeOptional(request.contactName()));
        supplier.setEmail(normalizedEmail);
        supplier.setPhone(normalizeOptional(request.phone()));
        supplier.setAddress(normalizeOptional(request.address()));
        supplier.setTaxId(normalizeOptional(request.taxId()));
        supplier.setActive(request.active() == null || request.active());
        supplier = supplierRepository.save(supplier);

        auditService.record(
                "SUPPLIER_CREATE",
                "SUPPLIER",
                supplier.getId(),
                "Created supplier " + supplier.getName(),
                Map.of("name", supplier.getName())
        );
        return supplierMapper.toResponse(supplier);
    }

    @Transactional
    public SupplierResponse updateSupplier(UUID supplierId, UpdateSupplierRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        Supplier supplier = supplierRepository.findByIdAndOrganizationId(supplierId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));

        String trimmedName = request.name().trim();
        String normalizedEmail = normalizeEmail(request.email());

        if (supplierRepository.existsByOrganizationIdAndNameIgnoreCaseAndIdNot(orgId, trimmedName, supplierId)) {
            throw new ConflictException("A supplier with this name already exists in this organization");
        }
        if (normalizedEmail != null
                && supplierRepository.existsByOrganizationIdAndEmailIgnoreCaseAndIdNot(orgId, normalizedEmail, supplierId)) {
            throw new ConflictException("A supplier with this email already exists in this organization");
        }

        supplier.setName(trimmedName);
        supplier.setContactName(normalizeOptional(request.contactName()));
        supplier.setEmail(normalizedEmail);
        supplier.setPhone(normalizeOptional(request.phone()));
        supplier.setAddress(normalizeOptional(request.address()));
        supplier.setTaxId(normalizeOptional(request.taxId()));
        if (request.active() != null) {
            supplier.setActive(request.active());
        }
        supplier = supplierRepository.save(supplier);

        auditService.record(
                "SUPPLIER_UPDATE",
                "SUPPLIER",
                supplier.getId(),
                "Updated supplier " + supplier.getName(),
                Map.of("name", supplier.getName(), "active", supplier.isActive())
        );
        return supplierMapper.toResponse(supplier);
    }

    @Transactional
    public void deleteSupplier(UUID supplierId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Supplier supplier = supplierRepository.findByIdAndOrganizationId(supplierId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));

        String name = supplier.getName();
        supplierRepository.delete(supplier);

        auditService.record(
                "SUPPLIER_DELETE",
                "SUPPLIER",
                supplierId,
                "Deleted supplier " + name,
                Map.of("name", name)
        );
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String normalizeEmail(String value) {
        String normalized = normalizeOptional(value);
        return normalized != null ? normalized.toLowerCase(Locale.ROOT) : null;
    }
}
