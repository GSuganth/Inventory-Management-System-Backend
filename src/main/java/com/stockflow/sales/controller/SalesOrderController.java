package com.stockflow.sales.controller;

import com.stockflow.common.dto.PageResponse;
import com.stockflow.sales.dto.CreateSalesOrderRequest;
import com.stockflow.sales.dto.FulfillSalesOrderRequest;
import com.stockflow.sales.dto.SalesOrderDetailResponse;
import com.stockflow.sales.dto.SalesOrderSummaryResponse;
import com.stockflow.sales.dto.UpdateSalesOrderRequest;
import com.stockflow.sales.entity.SalesOrderStatus;
import com.stockflow.sales.service.SalesOrderService;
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
@RequestMapping("/api/v1/sales-orders")
@RequiredArgsConstructor
@Tag(name = "Sales Orders", description = "Customer sales orders, lifecycle transitions, and warehouse stock shipments")
public class SalesOrderController {

    private final SalesOrderService salesOrderService;

    @GetMapping
    @Operation(summary = "List sales orders with pagination, sorting, search, and filters")
    public ResponseEntity<PageResponse<SalesOrderSummaryResponse>> listSalesOrders(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) SalesOrderStatus status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @PageableDefault(size = 20, sort = "orderDate", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(salesOrderService.listSalesOrders(
                search, status, customerId, warehouseId, fromDate, toDate, pageable));
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Get sales order details and line items")
    public ResponseEntity<SalesOrderDetailResponse> getSalesOrder(@PathVariable UUID orderId) {
        return ResponseEntity.ok(salesOrderService.getSalesOrder(orderId));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Create a new sales order (DRAFT or CONFIRMED)")
    public ResponseEntity<SalesOrderDetailResponse> createSalesOrder(
            @Valid @RequestBody CreateSalesOrderRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(salesOrderService.createSalesOrder(request, principal));
    }

    @PutMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Update a DRAFT sales order")
    public ResponseEntity<SalesOrderDetailResponse> updateSalesOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateSalesOrderRequest request) {
        return ResponseEntity.ok(salesOrderService.updateSalesOrder(orderId, request));
    }

    @PostMapping("/{orderId}/confirm")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Confirm a DRAFT sales order")
    public ResponseEntity<SalesOrderDetailResponse> confirmSalesOrder(@PathVariable UUID orderId) {
        return ResponseEntity.ok(salesOrderService.confirmSalesOrder(orderId));
    }

    @PostMapping("/{orderId}/fulfill")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER', 'STAFF')")
    @Operation(summary = "Fulfill sales order stock from source warehouse and create stock movements")
    public ResponseEntity<SalesOrderDetailResponse> fulfillSalesOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) FulfillSalesOrderRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(salesOrderService.fulfillSalesOrder(orderId, request, principal));
    }

    @PostMapping("/{orderId}/cancel")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Cancel a DRAFT or CONFIRMED sales order")
    public ResponseEntity<SalesOrderDetailResponse> cancelSalesOrder(@PathVariable UUID orderId) {
        return ResponseEntity.ok(salesOrderService.cancelSalesOrder(orderId));
    }

    @DeleteMapping("/{orderId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Delete a DRAFT sales order")
    public ResponseEntity<Void> deleteSalesOrder(@PathVariable UUID orderId) {
        salesOrderService.deleteSalesOrder(orderId);
        return ResponseEntity.noContent().build();
    }
}
