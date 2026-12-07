package com.stockflow.inventory.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.InsufficientStockException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.inventory.dto.AdjustStockRequest;
import com.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.inventory.dto.StockMovementResponse;
import com.stockflow.inventory.dto.TransferStockRequest;
import com.stockflow.inventory.dto.TransferStockResponse;
import com.stockflow.inventory.dto.UpdateReorderLevelRequest;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.entity.StockMovement;
import com.stockflow.inventory.mapper.InventoryMapper;
import com.stockflow.inventory.repository.InventoryRepository;
import com.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import com.stockflow.warehouse.entity.Warehouse;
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
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final StockMovementRepository stockMovementRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryMapper inventoryMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<InventoryResponse> listInventory(
            String search, UUID warehouseId, UUID productId, Boolean lowStockOnly, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<Inventory> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (warehouseId != null) {
                predicates.add(cb.equal(root.get("warehouse").get("id"), warehouseId));
            }
            if (productId != null) {
                predicates.add(cb.equal(root.get("product").get("id"), productId));
            }
            if (Boolean.TRUE.equals(lowStockOnly)) {
                predicates.add(cb.lessThanOrEqualTo(root.get("quantityOnHand"), root.get("reorderLevel")));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("product").get("name")), pattern),
                        cb.like(cb.lower(root.get("product").get("sku")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("name")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("code")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<InventoryResponse> page = inventoryRepository.findAll(spec, pageable).map(inventoryMapper::toResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public PageResponse<StockMovementResponse> listMovements(
            String search, UUID warehouseId, UUID productId, MovementType movementType, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<StockMovement> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (warehouseId != null) {
                predicates.add(cb.equal(root.get("warehouse").get("id"), warehouseId));
            }
            if (productId != null) {
                predicates.add(cb.equal(root.get("product").get("id"), productId));
            }
            if (movementType != null) {
                predicates.add(cb.equal(root.get("movementType"), movementType));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("product").get("name")), pattern),
                        cb.like(cb.lower(root.get("product").get("sku")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("code")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("reason"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<StockMovementResponse> page = stockMovementRepository
                .findAll(spec, pageable)
                .map(inventoryMapper::toMovementResponse);
        return PageResponse.from(page);
    }

    @Transactional
    public InventoryResponse adjustStock(AdjustStockRequest request, UserPrincipal principal) {
        if (request.movementType() != MovementType.ADJUSTMENT_IN
                && request.movementType() != MovementType.ADJUSTMENT_OUT) {
            throw new BusinessException("Manual stock adjustment must use ADJUSTMENT_IN or ADJUSTMENT_OUT");
        }

        UUID orgId = TenantContext.requireOrganizationId();
        Warehouse warehouse = requireActiveWarehouse(request.warehouseId(), orgId);
        Product product = requireActiveProduct(request.productId(), orgId);
        User actor = userRepository.getReferenceById(principal.getUserId());

        int delta = request.movementType() == MovementType.ADJUSTMENT_IN
                ? request.quantity()
                : -request.quantity();

        Inventory saved = applyStockChange(
                orgId,
                warehouse,
                product,
                request.movementType(),
                delta,
                ReferenceType.MANUAL_ADJUSTMENT,
                null,
                request.reorderLevel(),
                normalizeOptional(request.reason()),
                actor
        );

        auditService.record(
                "STOCK_ADJUST",
                "INVENTORY",
                saved.getId(),
                request.movementType() + " " + request.quantity() + " " + product.getSku()
                        + " in " + warehouse.getCode(),
                Map.of(
                        "warehouseCode", warehouse.getCode(),
                        "productSku", product.getSku(),
                        "movementType", request.movementType().name(),
                        "quantityDelta", delta,
                        "quantityOnHand", saved.getQuantityOnHand()
                )
        );
        return inventoryMapper.toResponse(saved);
    }

    @Transactional
    public TransferStockResponse transferStock(TransferStockRequest request, UserPrincipal principal) {
        if (request.sourceWarehouseId().equals(request.destinationWarehouseId())) {
            throw new BusinessException("Source and destination warehouses must be different");
        }

        UUID orgId = TenantContext.requireOrganizationId();
        Warehouse sourceWarehouse = requireActiveWarehouse(request.sourceWarehouseId(), orgId);
        Warehouse destinationWarehouse = requireActiveWarehouse(request.destinationWarehouseId(), orgId);
        Product product = requireActiveProduct(request.productId(), orgId);
        User actor = userRepository.getReferenceById(principal.getUserId());

        UUID transferId = UUID.randomUUID();
        String baseReason = normalizeOptional(request.reason());
        String outReason = baseReason != null
                ? baseReason
                : "Transfer to " + destinationWarehouse.getCode();
        String inReason = baseReason != null
                ? baseReason
                : "Transfer from " + sourceWarehouse.getCode();

        Inventory updatedSource = applyStockChange(
                orgId,
                sourceWarehouse,
                product,
                MovementType.TRANSFER_OUT,
                -request.quantity(),
                ReferenceType.STOCK_TRANSFER,
                transferId,
                null,
                outReason,
                actor
        );

        Inventory updatedDestination = applyStockChange(
                orgId,
                destinationWarehouse,
                product,
                MovementType.TRANSFER_IN,
                request.quantity(),
                ReferenceType.STOCK_TRANSFER,
                transferId,
                null,
                inReason,
                actor
        );

        auditService.record(
                "STOCK_TRANSFER",
                "INVENTORY",
                transferId,
                "Transferred " + request.quantity() + " " + product.getSku()
                        + " from " + sourceWarehouse.getCode() + " to " + destinationWarehouse.getCode(),
                Map.of(
                        "transferId", transferId.toString(),
                        "productSku", product.getSku(),
                        "sourceWarehouse", sourceWarehouse.getCode(),
                        "destinationWarehouse", destinationWarehouse.getCode(),
                        "quantity", request.quantity()
                )
        );

        return new TransferStockResponse(
                transferId,
                inventoryMapper.toResponse(updatedSource),
                inventoryMapper.toResponse(updatedDestination)
        );
    }

    @Transactional
    public InventoryResponse updateReorderLevel(UUID inventoryId, UpdateReorderLevelRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        Inventory inventory = inventoryRepository.findByIdAndOrganizationId(inventoryId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Inventory record not found"));

        inventory.setReorderLevel(request.reorderLevel());
        inventory = inventoryRepository.save(inventory);

        auditService.record(
                "REORDER_LEVEL_UPDATE",
                "INVENTORY",
                inventory.getId(),
                "Set reorder level to " + inventory.getReorderLevel()
                        + " for " + inventory.getProduct().getSku()
                        + " in " + inventory.getWarehouse().getCode(),
                Map.of("reorderLevel", inventory.getReorderLevel())
        );
        return inventoryMapper.toResponse(inventory);
    }

    @Transactional
    public Inventory applyStockChange(
            UUID organizationId,
            Warehouse warehouse,
            Product product,
            MovementType movementType,
            int quantityDelta,
            ReferenceType referenceType,
            UUID referenceId,
            Integer overrideReorderLevel,
            String reason,
            User actor) {
        if (quantityDelta == 0) {
            throw new BusinessException("Stock movement quantity cannot be zero");
        }

        Inventory inventory = inventoryRepository
                .findByOrganizationIdAndWarehouseIdAndProductId(organizationId, warehouse.getId(), product.getId())
                .orElseGet(() -> {
                    Inventory created = new Inventory();
                    created.setOrganizationId(organizationId);
                    created.setWarehouse(warehouse);
                    created.setProduct(product);
                    created.setQuantityOnHand(0);
                    created.setQuantityReserved(0);
                    created.setReorderLevel(
                            overrideReorderLevel != null ? overrideReorderLevel : product.getDefaultReorderLevel());
                    return created;
                });

        int before = inventory.getQuantityOnHand();
        int after = before + quantityDelta;

        if (after < 0) {
            throw new InsufficientStockException(
                    "Insufficient stock for " + product.getSku() + " in warehouse " + warehouse.getCode()
                            + " (on hand: " + before + ", requested deduction: " + Math.abs(quantityDelta) + ")");
        }
        if (after < inventory.getQuantityReserved()) {
            throw new InsufficientStockException(
                    "Cannot reduce stock for " + product.getSku() + " below reserved quantity ("
                            + inventory.getQuantityReserved() + ")");
        }

        inventory.setQuantityOnHand(after);
        if (overrideReorderLevel != null) {
            inventory.setReorderLevel(overrideReorderLevel);
        }
        Inventory savedInventory = inventoryRepository.saveAndFlush(inventory);

        StockMovement movement = new StockMovement();
        movement.setOrganizationId(organizationId);
        movement.setWarehouse(warehouse);
        movement.setProduct(product);
        movement.setMovementType(movementType);
        movement.setQuantityDelta(quantityDelta);
        movement.setQuantityBefore(before);
        movement.setQuantityAfter(after);
        movement.setReferenceType(referenceType);
        movement.setReferenceId(referenceId != null ? referenceId : savedInventory.getId());
        movement.setReason(reason);
        movement.setPerformedBy(actor);
        stockMovementRepository.save(movement);

        return savedInventory;
    }

    private Warehouse requireActiveWarehouse(UUID warehouseId, UUID orgId) {
        Warehouse warehouse = warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse not found"));
        if (!warehouse.isActive()) {
            throw new BusinessException("Warehouse '" + warehouse.getCode() + "' is inactive");
        }
        return warehouse;
    }

    private Product requireActiveProduct(UUID productId, UUID orgId) {
        Product product = productRepository.findByIdAndOrganizationId(productId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (!product.isActive()) {
            throw new BusinessException("Product '" + product.getSku() + "' is inactive");
        }
        return product;
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
