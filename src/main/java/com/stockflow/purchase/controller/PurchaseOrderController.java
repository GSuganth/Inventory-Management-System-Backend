package com.stockflow.purchase.controller;

import com.stockflow.common.dto.PageResponse;
import com.stockflow.purchase.dto.CreatePurchaseOrderRequest;
import com.stockflow.purchase.dto.PurchaseOrderDetailResponse;
import com.stockflow.purchase.dto.PurchaseOrderSummaryResponse;
import com.stockflow.purchase.dto.ReceivePurchaseOrderRequest;
import com.stockflow.purchase.dto.UpdatePurchaseOrderRequest;
import com.stockflow.purchase.entity.PurchaseOrderStatus;
import com.stockflow.purchase.service.PurchaseOrderService;
import com.stockflow.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
@Tag(name = "Purchase Orders", description = "Supplier purchase orders, lifecycle transitions, and warehouse stock receipts")
public class PurchaseOrderController {

    private final PurchaseOrderService purchaseOrderService;

    @GetMapping
    @Operation(summary = "List purchase orders with pagination, sorting, search, and filters")
    public ResponseEntity<PageResponse<PurchaseOrderSummaryResponse>> listPurchaseOrders(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) PurchaseOrderStatus status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @PageableDefault(size = 20, sort = "orderDate", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(purchaseOrderService.listPurchaseOrders(
                search, status, supplierId, warehouseId, fromDate, toDate, pageable));
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Get purchase order details and line items")
    public ResponseEntity<PurchaseOrderDetailResponse> getPurchaseOrder(@PathVariable UUID orderId) {
        return ResponseEntity.ok(purchaseOrderService.getPurchaseOrder(orderId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Create a new purchase order (DRAFT or ORDERED)")
    public ResponseEntity<PurchaseOrderDetailResponse> createPurchaseOrder(
            @Valid @RequestBody CreatePurchaseOrderRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(purchaseOrderService.createPurchaseOrder(request, principal));
    }

    @PutMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Update a DRAFT purchase order")
    public ResponseEntity<PurchaseOrderDetailResponse> updatePurchaseOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdatePurchaseOrderRequest request) {
        return ResponseEntity.ok(purchaseOrderService.updatePurchaseOrder(orderId, request));
    }

    @PostMapping("/{orderId}/order")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Submit a DRAFT purchase order (mark as ORDERED)")
    public ResponseEntity<PurchaseOrderDetailResponse> markAsOrdered(@PathVariable UUID orderId) {
        return ResponseEntity.ok(purchaseOrderService.markAsOrdered(orderId));
    }

    @PostMapping("/{orderId}/receive")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER', 'STAFF')")
    @Operation(summary = "Receive ordered stock into the target warehouse and create stock movements")
    public ResponseEntity<PurchaseOrderDetailResponse> receivePurchaseOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) ReceivePurchaseOrderRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(purchaseOrderService.receivePurchaseOrder(orderId, request, principal));
    }

    @PostMapping("/{orderId}/cancel")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Cancel a DRAFT or ORDERED purchase order")
    public ResponseEntity<PurchaseOrderDetailResponse> cancelPurchaseOrder(@PathVariable UUID orderId) {
        return ResponseEntity.ok(purchaseOrderService.cancelPurchaseOrder(orderId));
    }

    @DeleteMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Delete a DRAFT purchase order")
    public ResponseEntity<Void> deletePurchaseOrder(@PathVariable UUID orderId) {
        purchaseOrderService.deletePurchaseOrder(orderId);
        return ResponseEntity.noContent().build();
    }
}
