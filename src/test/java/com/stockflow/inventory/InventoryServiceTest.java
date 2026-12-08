package com.stockflow.inventory;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.InsufficientStockException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.inventory.dto.AdjustStockRequest;
import com.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.inventory.dto.TransferStockRequest;
import com.stockflow.inventory.dto.TransferStockResponse;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.entity.StockMovement;
import com.stockflow.inventory.mapper.InventoryMapper;
import com.stockflow.inventory.repository.InventoryRepository;
import com.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import com.stockflow.warehouse.entity.Warehouse;
import com.stockflow.warehouse.repository.WarehouseRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @Mock
    private WarehouseRepository warehouseRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuditService auditService;

    private InventoryService inventoryService;

    private UUID orgId;
    private UUID warehouseAId;
    private UUID warehouseBId;
    private UUID productId;
    private Warehouse warehouseA;
    private Warehouse warehouseB;
    private Product product;
    private User actor;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        inventoryService = new InventoryService(
                inventoryRepository,
                stockMovementRepository,
                warehouseRepository,
                productRepository,
                userRepository,
                new InventoryMapper(),
                auditService
        );

        orgId = UUID.randomUUID();
        warehouseAId = UUID.randomUUID();
        warehouseBId = UUID.randomUUID();
        productId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        TenantContext.setOrganizationId(orgId);

        warehouseA = new Warehouse();
        warehouseA.setId(warehouseAId);
        warehouseA.setOrganizationId(orgId);
        warehouseA.setCode("WH-A");
        warehouseA.setName("Warehouse A");
        warehouseA.setActive(true);

        warehouseB = new Warehouse();
        warehouseB.setId(warehouseBId);
        warehouseB.setOrganizationId(orgId);
        warehouseB.setCode("WH-B");
        warehouseB.setName("Warehouse B");
        warehouseB.setActive(true);

        product = new Product();
        product.setId(productId);
        product.setOrganizationId(orgId);
        product.setSku("SKU-100");
        product.setName("Widget");
        product.setUnitOfMeasure("PCS");
        product.setDefaultReorderLevel(5);
        product.setActive(true);

        actor = new User();
        actor.setId(userId);
        actor.setEmail("staff@stockflow.io");
        actor.setFullName("Staff User");

        principal = new UserPrincipal(userId, "staff@stockflow.io", "Staff User", "hash", true, orgId, Role.STAFF);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void adjustStock_in_createsInventoryAndMovementAtomically() {
        when(warehouseRepository.findByIdAndOrganizationId(warehouseAId, orgId)).thenReturn(Optional.of(warehouseA));
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(actor);
        when(inventoryRepository.findByOrganizationIdAndWarehouseIdAndProductId(orgId, warehouseAId, productId))
                .thenReturn(Optional.empty());
        when(inventoryRepository.saveAndFlush(any(Inventory.class))).thenAnswer(inv -> {
            Inventory saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });

        InventoryResponse response = inventoryService.adjustStock(
                new AdjustStockRequest(warehouseAId, productId, MovementType.ADJUSTMENT_IN, 25, null, "Opening count"),
                principal);

        assertThat(response.quantityOnHand()).isEqualTo(25);
        assertThat(response.reorderLevel()).isEqualTo(5);

        ArgumentCaptor<StockMovement> movementCaptor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movementCaptor.capture());
        StockMovement movement = movementCaptor.getValue();
        assertThat(movement.getMovementType()).isEqualTo(MovementType.ADJUSTMENT_IN);
        assertThat(movement.getQuantityBefore()).isZero();
        assertThat(movement.getQuantityAfter()).isEqualTo(25);
        assertThat(movement.getQuantityDelta()).isEqualTo(25);
        assertThat(movement.getReferenceType()).isEqualTo(ReferenceType.MANUAL_ADJUSTMENT);
    }

    @Test
    void adjustStock_outExceedingOnHand_throwsInsufficientStockAndSkipsSave() {
        Inventory existing = new Inventory();
        existing.setId(UUID.randomUUID());
        existing.setOrganizationId(orgId);
        existing.setWarehouse(warehouseA);
        existing.setProduct(product);
        existing.setQuantityOnHand(10);
        existing.setQuantityReserved(0);

        when(warehouseRepository.findByIdAndOrganizationId(warehouseAId, orgId)).thenReturn(Optional.of(warehouseA));
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(actor);
        when(inventoryRepository.findByOrganizationIdAndWarehouseIdAndProductId(orgId, warehouseAId, productId))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> inventoryService.adjustStock(
                new AdjustStockRequest(warehouseAId, productId, MovementType.ADJUSTMENT_OUT, 15, null, "Deduction"),
                principal))
                .isInstanceOf(InsufficientStockException.class);

        verify(inventoryRepository, never()).saveAndFlush(any());
        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void adjustStock_belowReservedQuantity_throwsInsufficientStock() {
        Inventory existing = new Inventory();
        existing.setId(UUID.randomUUID());
        existing.setOrganizationId(orgId);
        existing.setWarehouse(warehouseA);
        existing.setProduct(product);
        existing.setQuantityOnHand(10);
        existing.setQuantityReserved(8);

        when(warehouseRepository.findByIdAndOrganizationId(warehouseAId, orgId)).thenReturn(Optional.of(warehouseA));
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(actor);
        when(inventoryRepository.findByOrganizationIdAndWarehouseIdAndProductId(orgId, warehouseAId, productId))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> inventoryService.adjustStock(
                new AdjustStockRequest(warehouseAId, productId, MovementType.ADJUSTMENT_OUT, 5, null, "Shrinkage"),
                principal))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("reserved");

        verify(stockMovementRepository, never()).save(any());
    }

    @Test
    void adjustStock_rejectsNonManualMovementType() {
        assertThatThrownBy(() -> inventoryService.adjustStock(
                new AdjustStockRequest(warehouseAId, productId, MovementType.PURCHASE_RECEIPT, 5, null, "Wrong type"),
                principal))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void transferStock_createsPairedMovementsWithSharedTransferId() {
        Inventory source = new Inventory();
        source.setId(UUID.randomUUID());
        source.setOrganizationId(orgId);
        source.setWarehouse(warehouseA);
        source.setProduct(product);
        source.setQuantityOnHand(20);
        source.setQuantityReserved(0);

        when(warehouseRepository.findByIdAndOrganizationId(warehouseAId, orgId)).thenReturn(Optional.of(warehouseA));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseBId, orgId)).thenReturn(Optional.of(warehouseB));
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(actor);
        when(inventoryRepository.findByOrganizationIdAndWarehouseIdAndProductId(orgId, warehouseAId, productId))
                .thenReturn(Optional.of(source));
        when(inventoryRepository.findByOrganizationIdAndWarehouseIdAndProductId(orgId, warehouseBId, productId))
                .thenReturn(Optional.empty());
        when(inventoryRepository.saveAndFlush(any(Inventory.class))).thenAnswer(inv -> {
            Inventory saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });

        TransferStockResponse response = inventoryService.transferStock(
                new TransferStockRequest(warehouseAId, warehouseBId, productId, 12, "Rebalance"),
                principal);

        assertThat(response.sourceInventory().quantityOnHand()).isEqualTo(8);
        assertThat(response.destinationInventory().quantityOnHand()).isEqualTo(12);

        ArgumentCaptor<StockMovement> captor = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository, times(2)).save(captor.capture());
        List<StockMovement> movements = captor.getAllValues();

        assertThat(movements.get(0).getMovementType()).isEqualTo(MovementType.TRANSFER_OUT);
        assertThat(movements.get(0).getQuantityDelta()).isEqualTo(-12);
        assertThat(movements.get(1).getMovementType()).isEqualTo(MovementType.TRANSFER_IN);
        assertThat(movements.get(1).getQuantityDelta()).isEqualTo(12);
        assertThat(movements.get(0).getReferenceId()).isEqualTo(response.transferId());
        assertThat(movements.get(1).getReferenceId()).isEqualTo(response.transferId());
    }

    @Test
    void transferStock_propagatesOptimisticLockingFailure() {
        Inventory source = new Inventory();
        source.setId(UUID.randomUUID());
        source.setOrganizationId(orgId);
        source.setWarehouse(warehouseA);
        source.setProduct(product);
        source.setQuantityOnHand(20);

        when(warehouseRepository.findByIdAndOrganizationId(warehouseAId, orgId)).thenReturn(Optional.of(warehouseA));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseBId, orgId)).thenReturn(Optional.of(warehouseB));
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(actor);
        when(inventoryRepository.findByOrganizationIdAndWarehouseIdAndProductId(orgId, warehouseAId, productId))
                .thenReturn(Optional.of(source));
        when(inventoryRepository.saveAndFlush(any(Inventory.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Inventory.class, source.getId()));

        assertThatThrownBy(() -> inventoryService.transferStock(
                new TransferStockRequest(warehouseAId, warehouseBId, productId, 5, null),
                principal))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void adjustStock_crossTenantWarehouse_throwsResourceNotFound() {
        UUID foreignWarehouseId = UUID.randomUUID();
        when(warehouseRepository.findByIdAndOrganizationId(foreignWarehouseId, orgId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inventoryService.adjustStock(
                new AdjustStockRequest(foreignWarehouseId, productId, MovementType.ADJUSTMENT_IN, 5, null, null),
                principal))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
