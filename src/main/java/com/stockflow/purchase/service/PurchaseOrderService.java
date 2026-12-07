package com.stockflow.purchase.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.purchase.dto.CreatePurchaseOrderRequest;
import com.stockflow.purchase.dto.PurchaseOrderDetailResponse;
import com.stockflow.purchase.dto.PurchaseOrderItemRequest;
import com.stockflow.purchase.dto.PurchaseOrderSummaryResponse;
import com.stockflow.purchase.dto.ReceivePurchaseOrderItemRequest;
import com.stockflow.purchase.dto.ReceivePurchaseOrderRequest;
import com.stockflow.purchase.dto.UpdatePurchaseOrderRequest;
import com.stockflow.purchase.entity.PurchaseOrder;
import com.stockflow.purchase.entity.PurchaseOrderItem;
import com.stockflow.purchase.entity.PurchaseOrderStatus;
import com.stockflow.purchase.mapper.PurchaseOrderMapper;
import com.stockflow.purchase.repository.PurchaseOrderRepository;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.supplier.entity.Supplier;
import com.stockflow.supplier.repository.SupplierRepository;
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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PurchaseOrderService {

    private static final DateTimeFormatter PO_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final PurchaseOrderRepository purchaseOrderRepository;
    private final SupplierRepository supplierRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryService inventoryService;
    private final PurchaseOrderMapper purchaseOrderMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<PurchaseOrderSummaryResponse> listPurchaseOrders(
            String search,
            PurchaseOrderStatus status,
            UUID supplierId,
            UUID warehouseId,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<PurchaseOrder> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (supplierId != null) {
                predicates.add(cb.equal(root.get("supplier").get("id"), supplierId));
            }
            if (warehouseId != null) {
                predicates.add(cb.equal(root.get("warehouse").get("id"), warehouseId));
            }
            if (fromDate != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("orderDate"), fromDate));
            }
            if (toDate != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("orderDate"), toDate));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("poNumber")), pattern),
                        cb.like(cb.lower(root.get("supplier").get("name")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("name")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("code")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<PurchaseOrderSummaryResponse> page = purchaseOrderRepository
                .findAll(spec, pageable)
                .map(purchaseOrderMapper::toSummaryResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderDetailResponse getPurchaseOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        PurchaseOrder order = purchaseOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));
        return purchaseOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public PurchaseOrderDetailResponse createPurchaseOrder(
            CreatePurchaseOrderRequest request, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        validateDates(request.orderDate(), request.expectedDate());

        Supplier supplier = requireActiveSupplier(request.supplierId(), orgId);
        Warehouse warehouse = requireActiveWarehouse(request.warehouseId(), orgId);
        User creator = userRepository.getReferenceById(principal.getUserId());

        String poNumber = resolveUniquePoNumber(request.poNumber(), request.orderDate(), orgId, null);

        PurchaseOrder order = new PurchaseOrder();
        order.setOrganizationId(orgId);
        order.setPoNumber(poNumber);
        order.setSupplier(supplier);
        order.setWarehouse(warehouse);
        order.setStatus(Boolean.TRUE.equals(request.submitOrder())
                ? PurchaseOrderStatus.ORDERED
                : PurchaseOrderStatus.DRAFT);
        order.setOrderDate(request.orderDate());
        order.setExpectedDate(request.expectedDate());
        order.setNotes(normalizeOptional(request.notes()));
        order.setCreatedBy(creator);

        populateItemsAndTotals(order, request.items(), request.taxAmount(), orgId);
        order = purchaseOrderRepository.save(order);

        auditService.record(
                "PO_CREATE",
                "PURCHASE_ORDER",
                order.getId(),
                "Created purchase order " + order.getPoNumber() + " (" + order.getStatus() + ")",
                Map.of(
                        "poNumber", order.getPoNumber(),
                        "status", order.getStatus().name(),
                        "totalAmount", order.getTotalAmount()
                )
        );
        return purchaseOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public PurchaseOrderDetailResponse updatePurchaseOrder(
            UUID orderId, UpdatePurchaseOrderRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        PurchaseOrder order = purchaseOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));

        if (order.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessException("Only DRAFT purchase orders can be edited");
        }

        validateDates(request.orderDate(), request.expectedDate());
        Supplier supplier = requireActiveSupplier(request.supplierId(), orgId);
        Warehouse warehouse = requireActiveWarehouse(request.warehouseId(), orgId);

        String poNumber = request.poNumber() != null && !request.poNumber().isBlank()
                ? resolveUniquePoNumber(request.poNumber(), request.orderDate(), orgId, orderId)
                : order.getPoNumber();

        order.setPoNumber(poNumber);
        order.setSupplier(supplier);
        order.setWarehouse(warehouse);
        order.setOrderDate(request.orderDate());
        order.setExpectedDate(request.expectedDate());
        order.setNotes(normalizeOptional(request.notes()));

        order.getItems().clear();
        purchaseOrderRepository.saveAndFlush(order);

        populateItemsAndTotals(order, request.items(), request.taxAmount(), orgId);
        order = purchaseOrderRepository.save(order);

        auditService.record(
                "PO_UPDATE",
                "PURCHASE_ORDER",
                order.getId(),
                "Updated purchase order " + order.getPoNumber(),
                Map.of("poNumber", order.getPoNumber(), "totalAmount", order.getTotalAmount())
        );
        return purchaseOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public PurchaseOrderDetailResponse markAsOrdered(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        PurchaseOrder order = purchaseOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));

        if (order.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessException("Only DRAFT purchase orders can be marked as ORDERED");
        }
        if (order.getItems().isEmpty()) {
            throw new BusinessException("Cannot submit a purchase order with no line items");
        }

        order.setStatus(PurchaseOrderStatus.ORDERED);
        order = purchaseOrderRepository.save(order);

        auditService.record(
                "PO_ORDERED",
                "PURCHASE_ORDER",
                order.getId(),
                "Marked purchase order " + order.getPoNumber() + " as ORDERED",
                Map.of("poNumber", order.getPoNumber())
        );
        return purchaseOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public PurchaseOrderDetailResponse receivePurchaseOrder(
            UUID orderId, ReceivePurchaseOrderRequest request, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        PurchaseOrder order = purchaseOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));

        if (order.getStatus() != PurchaseOrderStatus.ORDERED
                && order.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
            throw new BusinessException(
                    "Purchase order in status " + order.getStatus() + " cannot be received");
        }

        Warehouse targetWarehouse = requireActiveWarehouse(order.getWarehouse().getId(), orgId);
        User actor = userRepository.getReferenceById(principal.getUserId());

        Map<UUID, Integer> quantitiesToReceive = resolveReceiveQuantities(order, request);
        if (quantitiesToReceive.isEmpty()) {
            throw new BusinessException("No remaining quantities to receive on this purchase order");
        }

        int totalUnitsReceivedNow = 0;
        for (PurchaseOrderItem item : order.getItems()) {
            Integer qty = quantitiesToReceive.get(item.getId());
            if (qty == null || qty <= 0) {
                continue;
            }
            int remaining = item.getRemainingQuantity();
            if (qty > remaining) {
                throw new BusinessException(
                        "Cannot receive " + qty + " units of " + item.getProduct().getSku()
                                + " (remaining ordered quantity is " + remaining + ")");
            }

            item.setQuantityReceived(item.getQuantityReceived() + qty);
            inventoryService.applyStockChange(
                    orgId,
                    targetWarehouse,
                    item.getProduct(),
                    MovementType.PURCHASE_RECEIPT,
                    qty,
                    ReferenceType.PURCHASE_ORDER,
                    order.getId(),
                    null,
                    "PO " + order.getPoNumber() + " receipt",
                    actor
            );
            totalUnitsReceivedNow += qty;
        }

        boolean allReceived = order.getItems().stream()
                .allMatch(item -> item.getRemainingQuantity() == 0);
        if (allReceived) {
            order.setStatus(PurchaseOrderStatus.RECEIVED);
            order.setReceivedAt(Instant.now());
        } else {
            order.setStatus(PurchaseOrderStatus.PARTIALLY_RECEIVED);
        }

        order = purchaseOrderRepository.save(order);

        auditService.record(
                "PO_RECEIVE",
                "PURCHASE_ORDER",
                order.getId(),
                "Received " + totalUnitsReceivedNow + " units on purchase order "
                        + order.getPoNumber() + " (" + order.getStatus() + ")",
                Map.of(
                        "poNumber", order.getPoNumber(),
                        "status", order.getStatus().name(),
                        "unitsReceived", totalUnitsReceivedNow
                )
        );
        return purchaseOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public PurchaseOrderDetailResponse cancelPurchaseOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        PurchaseOrder order = purchaseOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));

        if (order.getStatus() != PurchaseOrderStatus.DRAFT
                && order.getStatus() != PurchaseOrderStatus.ORDERED) {
            throw new BusinessException(
                    "Purchase order in status " + order.getStatus() + " cannot be cancelled");
        }

        order.setStatus(PurchaseOrderStatus.CANCELLED);
        order = purchaseOrderRepository.save(order);

        auditService.record(
                "PO_CANCEL",
                "PURCHASE_ORDER",
                order.getId(),
                "Cancelled purchase order " + order.getPoNumber(),
                Map.of("poNumber", order.getPoNumber())
        );
        return purchaseOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public void deletePurchaseOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        PurchaseOrder order = purchaseOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order not found"));

        if (order.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessException("Only DRAFT purchase orders can be deleted");
        }

        String poNumber = order.getPoNumber();
        purchaseOrderRepository.delete(order);

        auditService.record(
                "PO_DELETE",
                "PURCHASE_ORDER",
                orderId,
                "Deleted draft purchase order " + poNumber,
                Map.of("poNumber", poNumber)
        );
    }

    private Map<UUID, Integer> resolveReceiveQuantities(
            PurchaseOrder order, ReceivePurchaseOrderRequest request) {
        Map<UUID, Integer> result = new HashMap<>();
        if (request == null || request.items() == null || request.items().isEmpty()) {
            for (PurchaseOrderItem item : order.getItems()) {
                if (item.getRemainingQuantity() > 0) {
                    result.put(item.getId(), item.getRemainingQuantity());
                }
            }
            return result;
        }

        Map<UUID, PurchaseOrderItem> itemsById = new HashMap<>();
        for (PurchaseOrderItem item : order.getItems()) {
            itemsById.put(item.getId(), item);
        }

        for (ReceivePurchaseOrderItemRequest reqItem : request.items()) {
            if (!itemsById.containsKey(reqItem.itemId())) {
                throw new ResourceNotFoundException("Purchase order item not found on this order");
            }
            if (result.putIfAbsent(reqItem.itemId(), reqItem.quantityToReceive()) != null) {
                throw new BusinessException("Duplicate order item ID in receive request");
            }
        }
        return result;
    }

    private void populateItemsAndTotals(
            PurchaseOrder order,
            List<PurchaseOrderItemRequest> itemRequests,
            BigDecimal rawTaxAmount,
            UUID orgId) {
        Set<UUID> seenProductIds = new HashSet<>();
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (PurchaseOrderItemRequest itemReq : itemRequests) {
            if (!seenProductIds.add(itemReq.productId())) {
                throw new BusinessException(
                        "Duplicate product in purchase order line items; combine quantities into one line");
            }

            Product product = requireActiveProduct(itemReq.productId(), orgId);
            BigDecimal unitCost = itemReq.unitCost().setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unitCost
                    .multiply(BigDecimal.valueOf(itemReq.quantityOrdered()))
                    .setScale(2, RoundingMode.HALF_UP);

            PurchaseOrderItem item = new PurchaseOrderItem();
            item.setOrganizationId(orgId);
            item.setPurchaseOrder(order);
            item.setProduct(product);
            item.setQuantityOrdered(itemReq.quantityOrdered());
            item.setQuantityReceived(0);
            item.setUnitCost(unitCost);
            item.setLineTotal(lineTotal);
            order.getItems().add(item);

            subtotal = subtotal.add(lineTotal);
        }

        BigDecimal taxAmount = rawTaxAmount != null
                ? rawTaxAmount.setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        order.setSubtotal(subtotal);
        order.setTaxAmount(taxAmount);
        order.setTotalAmount(subtotal.add(taxAmount));
    }

    private String resolveUniquePoNumber(
            String requestedPoNumber, LocalDate orderDate, UUID orgId, UUID excludingOrderId) {
        if (requestedPoNumber != null && !requestedPoNumber.isBlank()) {
            String normalized = requestedPoNumber.trim().toUpperCase(Locale.ROOT);
            boolean exists = excludingOrderId == null
                    ? purchaseOrderRepository.existsByOrganizationIdAndPoNumberIgnoreCase(orgId, normalized)
                    : purchaseOrderRepository.existsByOrganizationIdAndPoNumberIgnoreCaseAndIdNot(
                            orgId, normalized, excludingOrderId);
            if (exists) {
                throw new ConflictException("Purchase order number '" + normalized + "' already exists");
            }
            return normalized;
        }

        String datePart = orderDate.format(PO_DATE_FORMAT);
        for (int attempt = 0; attempt < 10; attempt++) {
            String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
            String candidate = "PO-" + datePart + "-" + suffix;
            if (!purchaseOrderRepository.existsByOrganizationIdAndPoNumberIgnoreCase(orgId, candidate)) {
                return candidate;
            }
        }
        return "PO-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
    }

    private Supplier requireActiveSupplier(UUID supplierId, UUID orgId) {
        Supplier supplier = supplierRepository.findByIdAndOrganizationId(supplierId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier not found"));
        if (!supplier.isActive()) {
            throw new BusinessException("Supplier '" + supplier.getName() + "' is inactive");
        }
        return supplier;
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

    private static void validateDates(LocalDate orderDate, LocalDate expectedDate) {
        if (expectedDate != null && expectedDate.isBefore(orderDate)) {
            throw new BusinessException("Expected date cannot be earlier than order date");
        }
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
