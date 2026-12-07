package com.stockflow.inventory.controller;

import com.stockflow.common.dto.PageResponse;
import com.stockflow.inventory.dto.AdjustStockRequest;
import com.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.inventory.dto.StockMovementResponse;
import com.stockflow.inventory.dto.TransferStockRequest;
import com.stockflow.inventory.dto.TransferStockResponse;
import com.stockflow.inventory.dto.UpdateReorderLevelRequest;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.security.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
@Tag(name = "Inventory", description = "Warehouse stock levels, manual adjustments, transfers, and movement ledger")
public class InventoryController {

    private final InventoryService inventoryService;

    @GetMapping
    @Operation(summary = "List inventory stock levels with search, warehouse/product/low-stock filtering, and pagination")
    public ResponseEntity<PageResponse<InventoryResponse>> listInventory(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) Boolean lowStockOnly,
            @PageableDefault(size = 20, sort = "updatedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(inventoryService.listInventory(search, warehouseId, productId, lowStockOnly, pageable));
    }

    @PostMapping("/adjustments")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER', 'STAFF')")
    @Operation(summary = "Perform a manual stock adjustment (in or out) and record a stock movement")
    public ResponseEntity<InventoryResponse> adjustStock(
            @Valid @RequestBody AdjustStockRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(inventoryService.adjustStock(request, principal));
    }

    @PostMapping("/transfers")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER', 'STAFF')")
    @Operation(summary = "Atomically transfer stock between two warehouses")
    public ResponseEntity<TransferStockResponse> transferStock(
            @Valid @RequestBody TransferStockRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(inventoryService.transferStock(request, principal));
    }

    @PatchMapping("/{inventoryId}/reorder-level")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'MANAGER')")
    @Operation(summary = "Update reorder threshold for an inventory item")
    public ResponseEntity<InventoryResponse> updateReorderLevel(
            @PathVariable UUID inventoryId,
            @Valid @RequestBody UpdateReorderLevelRequest request) {
        return ResponseEntity.ok(inventoryService.updateReorderLevel(inventoryId, request));
    }

    @GetMapping("/movements")
    @Operation(summary = "List immutable stock movement history")
    public ResponseEntity<PageResponse<StockMovementResponse>> listMovements(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) MovementType movementType,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(
                inventoryService.listMovements(search, warehouseId, productId, movementType, pageable));
    }
}
