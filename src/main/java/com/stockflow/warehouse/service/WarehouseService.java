package com.stockflow.warehouse.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.security.TenantContext;
import com.stockflow.warehouse.dto.CreateWarehouseRequest;
import com.stockflow.warehouse.dto.UpdateWarehouseRequest;
import com.stockflow.warehouse.dto.WarehouseResponse;
import com.stockflow.warehouse.dto.WarehouseSummary;
import com.stockflow.warehouse.entity.Warehouse;
import com.stockflow.warehouse.mapper.WarehouseMapper;
import com.stockflow.warehouse.repository.WarehouseRepository;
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
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;
    private final WarehouseMapper warehouseMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<WarehouseResponse> listWarehouses(String search, Boolean active, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Warehouse> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("code")), pattern),
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("address"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<WarehouseResponse> page = warehouseRepository.findAll(spec, pageable).map(warehouseMapper::toResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public List<WarehouseSummary> listActiveOptions() {
        UUID orgId = TenantContext.requireOrganizationId();
        return warehouseRepository.findAllByOrganizationIdAndActiveTrueOrderByIsDefaultDescNameAsc(orgId)
                .stream()
                .map(warehouseMapper::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public WarehouseResponse getWarehouse(UUID warehouseId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Warehouse warehouse = warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));
        return warehouseMapper.toResponse(warehouse);
    }

    @Transactional
    public WarehouseResponse createWarehouse(CreateWarehouseRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);

        if (warehouseRepository.existsByOrganizationIdAndCodeIgnoreCase(orgId, normalizedCode)) {
            throw new ConflictException("A warehouse with code '" + normalizedCode + "' already exists in this organization");
        }

        boolean nextDefault = Boolean.TRUE.equals(request.isDefault());
        boolean nextActive = request.active() == null || request.active();
        if (nextDefault && !nextActive) {
            throw new BusinessException("Default warehouse must be active");
        }
        if (nextDefault) {
            warehouseRepository.clearDefaultForOrganization(orgId);
        }

        Warehouse warehouse = new Warehouse();
        warehouse.setOrganizationId(orgId);
        warehouse.setCode(normalizedCode);
        warehouse.setName(request.name().trim());
        warehouse.setAddress(normalizeOptional(request.address()));
        warehouse.setDefault(nextDefault);
        warehouse.setActive(nextActive);
        warehouse = warehouseRepository.save(warehouse);

        auditService.record(
                "WAREHOUSE_CREATE",
                "WAREHOUSE",
                warehouse.getId(),
                "Created warehouse " + warehouse.getName() + " (" + warehouse.getCode() + ")",
                Map.of("code", warehouse.getCode(), "isDefault", warehouse.isDefault())
        );
        return warehouseMapper.toResponse(warehouse);
    }

    @Transactional
    public WarehouseResponse updateWarehouse(UUID warehouseId, UpdateWarehouseRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        Warehouse warehouse = warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));

        String normalizedCode = request.code().trim().toUpperCase(Locale.ROOT);
        if (warehouseRepository.existsByOrganizationIdAndCodeIgnoreCaseAndIdNot(orgId, normalizedCode, warehouseId)) {
            throw new ConflictException("A warehouse with code '" + normalizedCode + "' already exists in this organization");
        }

        boolean nextDefault = request.isDefault() != null ? request.isDefault() : warehouse.isDefault();
        boolean nextActive = request.active() != null ? request.active() : warehouse.isActive();
        if (nextDefault && !nextActive) {
            throw new BusinessException("Default warehouse cannot be deactivated. Assign another default warehouse first.");
        }
        if (nextDefault && !warehouse.isDefault()) {
            warehouseRepository.clearDefaultForOrganization(orgId);
        }

        warehouse.setCode(normalizedCode);
        warehouse.setName(request.name().trim());
        warehouse.setAddress(normalizeOptional(request.address()));
        warehouse.setDefault(nextDefault);
        warehouse.setActive(nextActive);
        warehouse = warehouseRepository.save(warehouse);

        auditService.record(
                "WAREHOUSE_UPDATE",
                "WAREHOUSE",
                warehouse.getId(),
                "Updated warehouse " + warehouse.getName() + " (" + warehouse.getCode() + ")",
                Map.of("code", warehouse.getCode(), "isDefault", warehouse.isDefault(), "active", warehouse.isActive())
        );
        return warehouseMapper.toResponse(warehouse);
    }

    @Transactional
    public void deleteWarehouse(UUID warehouseId) {
        UUID orgId = TenantContext.requireOrganizationId();
        Warehouse warehouse = warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));

        String code = warehouse.getCode();
        String name = warehouse.getName();
        warehouseRepository.delete(warehouse);

        auditService.record(
                "WAREHOUSE_DELETE",
                "WAREHOUSE",
                warehouseId,
                "Deleted warehouse " + name + " (" + code + ")",
                Map.of("code", code)
        );
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
