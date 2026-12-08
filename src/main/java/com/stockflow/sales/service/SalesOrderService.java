package com.stockflow.sales.service;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.customer.entity.Customer;
import com.stockflow.customer.repository.CustomerRepository;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.sales.dto.CreateSalesOrderRequest;
import com.stockflow.sales.dto.FulfillSalesOrderItemRequest;
import com.stockflow.sales.dto.FulfillSalesOrderRequest;
import com.stockflow.sales.dto.SalesOrderDetailResponse;
import com.stockflow.sales.dto.SalesOrderItemRequest;
import com.stockflow.sales.dto.SalesOrderSummaryResponse;
import com.stockflow.sales.dto.UpdateSalesOrderRequest;
import com.stockflow.sales.entity.SalesOrder;
import com.stockflow.sales.entity.SalesOrderItem;
import com.stockflow.sales.entity.SalesOrderStatus;
import com.stockflow.sales.mapper.SalesOrderMapper;
import com.stockflow.sales.repository.SalesOrderRepository;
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
public class SalesOrderService {

    private static final DateTimeFormatter SO_DATE_FORMAT = DateTimeFormatter.BASIC_ISO_DATE;

    private final SalesOrderRepository salesOrderRepository;
    private final CustomerRepository customerRepository;
    private final WarehouseRepository warehouseRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryService inventoryService;
    private final SalesOrderMapper salesOrderMapper;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<SalesOrderSummaryResponse> listSalesOrders(
            String search,
            SalesOrderStatus status,
            UUID customerId,
            UUID warehouseId,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<SalesOrder> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (customerId != null) {
                predicates.add(cb.equal(root.get("customer").get("id"), customerId));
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
                        cb.like(cb.lower(root.get("soNumber")), pattern),
                        cb.like(cb.lower(root.get("customer").get("name")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("name")), pattern),
                        cb.like(cb.lower(root.get("warehouse").get("code")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<SalesOrderSummaryResponse> page = salesOrderRepository
                .findAll(spec, pageable)
                .map(salesOrderMapper::toSummaryResponse);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public SalesOrderDetailResponse getSalesOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        SalesOrder order = salesOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found"));
        return salesOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public SalesOrderDetailResponse createSalesOrder(
            CreateSalesOrderRequest request, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();

        Customer customer = requireActiveCustomer(request.customerId(), orgId);
        Warehouse warehouse = requireActiveWarehouse(request.warehouseId(), orgId);
        User creator = userRepository.getReferenceById(principal.getUserId());

        String soNumber = resolveUniqueSoNumber(request.soNumber(), request.orderDate(), orgId, null);

        SalesOrder order = new SalesOrder();
        order.setOrganizationId(orgId);
        order.setSoNumber(soNumber);
        order.setCustomer(customer);
        order.setWarehouse(warehouse);
        order.setStatus(Boolean.TRUE.equals(request.confirmOrder())
                ? SalesOrderStatus.CONFIRMED
                : SalesOrderStatus.DRAFT);
        order.setOrderDate(request.orderDate());
        order.setNotes(normalizeOptional(request.notes()));
        order.setCreatedBy(creator);

        populateItemsAndTotals(order, request.items(), request.taxAmount(), orgId);
        order = salesOrderRepository.save(order);

        auditService.record(
                "SO_CREATE",
                "SALES_ORDER",
                order.getId(),
                "Created sales order " + order.getSoNumber() + " (" + order.getStatus() + ")",
                Map.of(
                        "soNumber", order.getSoNumber(),
                        "status", order.getStatus().name(),
                        "totalAmount", order.getTotalAmount()
                )
        );
        return salesOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public SalesOrderDetailResponse updateSalesOrder(
            UUID orderId, UpdateSalesOrderRequest request) {
        UUID orgId = TenantContext.requireOrganizationId();
        SalesOrder order = salesOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found"));

        if (order.getStatus() != SalesOrderStatus.DRAFT) {
            throw new BusinessException("Only DRAFT sales orders can be edited");
        }

        Customer customer = requireActiveCustomer(request.customerId(), orgId);
        Warehouse warehouse = requireActiveWarehouse(request.warehouseId(), orgId);

        String soNumber = request.soNumber() != null && !request.soNumber().isBlank()
                ? resolveUniqueSoNumber(request.soNumber(), request.orderDate(), orgId, orderId)
                : order.getSoNumber();

        order.setSoNumber(soNumber);
        order.setCustomer(customer);
        order.setWarehouse(warehouse);
        order.setOrderDate(request.orderDate());
        order.setNotes(normalizeOptional(request.notes()));

        order.getItems().clear();
        salesOrderRepository.saveAndFlush(order);

        populateItemsAndTotals(order, request.items(), request.taxAmount(), orgId);
        order = salesOrderRepository.save(order);

        auditService.record(
                "SO_UPDATE",
                "SALES_ORDER",
                order.getId(),
                "Updated sales order " + order.getSoNumber(),
                Map.of("soNumber", order.getSoNumber(), "totalAmount", order.getTotalAmount())
        );
        return salesOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public SalesOrderDetailResponse confirmSalesOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        SalesOrder order = salesOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found"));

        if (order.getStatus() != SalesOrderStatus.DRAFT) {
            throw new BusinessException("Only DRAFT sales orders can be confirmed");
        }
        if (order.getItems().isEmpty()) {
            throw new BusinessException("Cannot confirm a sales order with no line items");
        }

        order.setStatus(SalesOrderStatus.CONFIRMED);
        order = salesOrderRepository.save(order);

        auditService.record(
                "SO_CONFIRMED",
                "SALES_ORDER",
                order.getId(),
                "Confirmed sales order " + order.getSoNumber(),
                Map.of("soNumber", order.getSoNumber())
        );
        return salesOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public SalesOrderDetailResponse fulfillSalesOrder(
            UUID orderId, FulfillSalesOrderRequest request, UserPrincipal principal) {
        UUID orgId = TenantContext.requireOrganizationId();
        SalesOrder order = salesOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found"));

        if (order.getStatus() != SalesOrderStatus.CONFIRMED
                && order.getStatus() != SalesOrderStatus.PARTIALLY_FULFILLED) {
            throw new BusinessException(
                    "Sales order in status " + order.getStatus() + " cannot be fulfilled");
        }

        Warehouse sourceWarehouse = requireActiveWarehouse(order.getWarehouse().getId(), orgId);
        User actor = userRepository.getReferenceById(principal.getUserId());

        Map<UUID, Integer> quantitiesToFulfill = resolveFulfillQuantities(order, request);
        if (quantitiesToFulfill.isEmpty()) {
            throw new BusinessException("No remaining quantities to fulfill on this sales order");
        }

        int totalUnitsFulfilledNow = 0;
        for (SalesOrderItem item : order.getItems()) {
            Integer qty = quantitiesToFulfill.get(item.getId());
            if (qty == null || qty <= 0) {
                continue;
            }
            int remaining = item.getRemainingQuantity();
            if (qty > remaining) {
                throw new BusinessException(
                        "Cannot fulfill " + qty + " units of " + item.getProduct().getSku()
                                + " (remaining ordered quantity is " + remaining + ")");
            }

            item.setQuantityFulfilled(item.getQuantityFulfilled() + qty);
            inventoryService.applyStockChange(
                    orgId,
                    sourceWarehouse,
                    item.getProduct(),
                    MovementType.SALES_SHIPMENT,
                    -qty,
                    ReferenceType.SALES_ORDER,
                    order.getId(),
                    null,
                    "SO " + order.getSoNumber() + " shipment",
                    actor
            );
            totalUnitsFulfilledNow += qty;
        }

        boolean allFulfilled = order.getItems().stream()
                .allMatch(item -> item.getRemainingQuantity() == 0);
        if (allFulfilled) {
            order.setStatus(SalesOrderStatus.FULFILLED);
            order.setFulfilledAt(Instant.now());
        } else {
            order.setStatus(SalesOrderStatus.PARTIALLY_FULFILLED);
        }

        order = salesOrderRepository.save(order);

        auditService.record(
                "SO_FULFILL",
                "SALES_ORDER",
                order.getId(),
                "Fulfilled " + totalUnitsFulfilledNow + " units on sales order "
                        + order.getSoNumber() + " (" + order.getStatus() + ")",
                Map.of(
                        "soNumber", order.getSoNumber(),
                        "status", order.getStatus().name(),
                        "unitsFulfilled", totalUnitsFulfilledNow
                )
        );
        return salesOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public SalesOrderDetailResponse cancelSalesOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        SalesOrder order = salesOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found"));

        if (order.getStatus() != SalesOrderStatus.DRAFT
                && order.getStatus() != SalesOrderStatus.CONFIRMED) {
            throw new BusinessException(
                    "Sales order in status " + order.getStatus() + " cannot be cancelled");
        }

        order.setStatus(SalesOrderStatus.CANCELLED);
        order = salesOrderRepository.save(order);

        auditService.record(
                "SO_CANCEL",
                "SALES_ORDER",
                order.getId(),
                "Cancelled sales order " + order.getSoNumber(),
                Map.of("soNumber", order.getSoNumber())
        );
        return salesOrderMapper.toDetailResponse(order);
    }

    @Transactional
    public void deleteSalesOrder(UUID orderId) {
        UUID orgId = TenantContext.requireOrganizationId();
        SalesOrder order = salesOrderRepository
                .findWithDetailsByIdAndOrganizationId(orderId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order not found"));

        if (order.getStatus() != SalesOrderStatus.DRAFT) {
            throw new BusinessException("Only DRAFT sales orders can be deleted");
        }

        String soNumber = order.getSoNumber();
        salesOrderRepository.delete(order);

        auditService.record(
                "SO_DELETE",
                "SALES_ORDER",
                orderId,
                "Deleted draft sales order " + soNumber,
                Map.of("soNumber", soNumber)
        );
    }

    private Map<UUID, Integer> resolveFulfillQuantities(
            SalesOrder order, FulfillSalesOrderRequest request) {
        Map<UUID, Integer> result = new HashMap<>();
        if (request == null || request.items() == null || request.items().isEmpty()) {
            for (SalesOrderItem item : order.getItems()) {
                if (item.getRemainingQuantity() > 0) {
                    result.put(item.getId(), item.getRemainingQuantity());
                }
            }
            return result;
        }

        Map<UUID, SalesOrderItem> itemsById = new HashMap<>();
        for (SalesOrderItem item : order.getItems()) {
            itemsById.put(item.getId(), item);
        }

        for (FulfillSalesOrderItemRequest reqItem : request.items()) {
            if (!itemsById.containsKey(reqItem.itemId())) {
                throw new ResourceNotFoundException("Sales order item not found on this order");
            }
            if (result.putIfAbsent(reqItem.itemId(), reqItem.quantityToFulfill()) != null) {
                throw new BusinessException("Duplicate order item ID in fulfill request");
            }
        }
        return result;
    }

    private void populateItemsAndTotals(
            SalesOrder order,
            List<SalesOrderItemRequest> itemRequests,
            BigDecimal rawTaxAmount,
            UUID orgId) {
        Set<UUID> seenProductIds = new HashSet<>();
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (SalesOrderItemRequest itemReq : itemRequests) {
            if (!seenProductIds.add(itemReq.productId())) {
                throw new BusinessException(
                        "Duplicate product in sales order line items; combine quantities into one line");
            }

            Product product = requireActiveProduct(itemReq.productId(), orgId);
            BigDecimal unitPrice = itemReq.unitPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unitPrice
                    .multiply(BigDecimal.valueOf(itemReq.quantityOrdered()))
                    .setScale(2, RoundingMode.HALF_UP);

            SalesOrderItem item = new SalesOrderItem();
            item.setOrganizationId(orgId);
            item.setSalesOrder(order);
            item.setProduct(product);
            item.setQuantityOrdered(itemReq.quantityOrdered());
            item.setQuantityFulfilled(0);
            item.setUnitPrice(unitPrice);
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

    private String resolveUniqueSoNumber(
            String requestedSoNumber, LocalDate orderDate, UUID orgId, UUID excludingOrderId) {
        if (requestedSoNumber != null && !requestedSoNumber.isBlank()) {
            String normalized = requestedSoNumber.trim().toUpperCase(Locale.ROOT);
            boolean exists = excludingOrderId == null
                    ? salesOrderRepository.existsByOrganizationIdAndSoNumberIgnoreCase(orgId, normalized)
                    : salesOrderRepository.existsByOrganizationIdAndSoNumberIgnoreCaseAndIdNot(
                            orgId, normalized, excludingOrderId);
            if (exists) {
                throw new ConflictException("Sales order number '" + normalized + "' already exists");
            }
            return normalized;
        }

        String datePart = orderDate.format(SO_DATE_FORMAT);
        for (int attempt = 0; attempt < 10; attempt++) {
            String suffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
            String candidate = "SO-" + datePart + "-" + suffix;
            if (!salesOrderRepository.existsByOrganizationIdAndSoNumberIgnoreCase(orgId, candidate)) {
                return candidate;
            }
        }
        return "SO-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT);
    }

    private Customer requireActiveCustomer(UUID customerId, UUID orgId) {
        Customer customer = customerRepository.findByIdAndOrganizationId(customerId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found"));
        if (!customer.isActive()) {
            throw new BusinessException("Customer '" + customer.getName() + "' is inactive");
        }
        return customer;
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
