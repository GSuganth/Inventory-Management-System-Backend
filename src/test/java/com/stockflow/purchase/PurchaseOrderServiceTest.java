package com.stockflow.purchase;

import com.stockflow.audit.service.AuditService;
import com.stockflow.common.exception.BusinessException;
import com.stockflow.common.exception.ResourceNotFoundException;
import com.stockflow.inventory.entity.Inventory;
import com.stockflow.inventory.entity.MovementType;
import com.stockflow.inventory.entity.ReferenceType;
import com.stockflow.inventory.service.InventoryService;
import com.stockflow.organization.entity.Role;
import com.stockflow.product.entity.Product;
import com.stockflow.product.repository.ProductRepository;
import com.stockflow.purchase.dto.CreatePurchaseOrderRequest;
import com.stockflow.purchase.dto.PurchaseOrderDetailResponse;
import com.stockflow.purchase.dto.PurchaseOrderItemRequest;
import com.stockflow.purchase.dto.ReceivePurchaseOrderItemRequest;
import com.stockflow.purchase.dto.ReceivePurchaseOrderRequest;
import com.stockflow.purchase.entity.PurchaseOrder;
import com.stockflow.purchase.entity.PurchaseOrderItem;
import com.stockflow.purchase.entity.PurchaseOrderStatus;
import com.stockflow.purchase.mapper.PurchaseOrderMapper;
import com.stockflow.purchase.repository.PurchaseOrderRepository;
import com.stockflow.purchase.service.PurchaseOrderService;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import com.stockflow.supplier.entity.Supplier;
import com.stockflow.supplier.repository.SupplierRepository;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import com.stockflow.warehouse.entity.Warehouse;
import com.stockflow.warehouse.repository.WarehouseRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PurchaseOrderServiceTest {

    @Mock
    private PurchaseOrderRepository purchaseOrderRepository;
    @Mock
    private SupplierRepository supplierRepository;
    @Mock
    private WarehouseRepository warehouseRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private InventoryService inventoryService;
    @Mock
    private AuditService auditService;

    private PurchaseOrderService purchaseOrderService;

    private UUID orgId;
    private UUID supplierId;
    private UUID warehouseId;
    private UUID productId;
    private Supplier supplier;
    private Warehouse warehouse;
    private Product product;
    private User user;
    private UserPrincipal principal;

    @BeforeEach
    void setUp() {
        purchaseOrderService = new PurchaseOrderService(
                purchaseOrderRepository,
                supplierRepository,
                warehouseRepository,
                productRepository,
                userRepository,
                inventoryService,
                new PurchaseOrderMapper(),
                auditService
        );

        orgId = UUID.randomUUID();
        supplierId = UUID.randomUUID();
        warehouseId = UUID.randomUUID();
        productId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        TenantContext.setOrganizationId(orgId);

        supplier = new Supplier();
        supplier.setId(supplierId);
        supplier.setOrganizationId(orgId);
        supplier.setName("Acme Vendor");
        supplier.setActive(true);

        warehouse = new Warehouse();
        warehouse.setId(warehouseId);
        warehouse.setOrganizationId(orgId);
        warehouse.setCode("WH-1");
        warehouse.setName("Main");
        warehouse.setActive(true);

        product = new Product();
        product.setId(productId);
        product.setOrganizationId(orgId);
        product.setSku("SKU-1");
        product.setName("Bolt");
        product.setUnitOfMeasure("PCS");
        product.setActive(true);

        user = new User();
        user.setId(userId);
        user.setFullName("Manager");
        principal = new UserPrincipal(userId, "mgr@stockflow.io", "Manager", "hash", true, orgId, Role.MANAGER);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void createPurchaseOrder_computesBigDecimalTotalsAccurately() {
        when(supplierRepository.findByIdAndOrganizationId(supplierId, orgId)).thenReturn(Optional.of(supplier));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)).thenReturn(Optional.of(warehouse));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(user);
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> {
            PurchaseOrder po = inv.getArgument(0);
            po.setId(UUID.randomUUID());
            return po;
        });

        PurchaseOrderDetailResponse response = purchaseOrderService.createPurchaseOrder(
                new CreatePurchaseOrderRequest(
                        null,
                        supplierId,
                        warehouseId,
                        LocalDate.now(),
                        LocalDate.now().plusDays(3),
                        new BigDecimal("4.55"),
                        null,
                        false,
                        List.of(new PurchaseOrderItemRequest(productId, 3, new BigDecimal("19.99")))
                ),
                principal);

        assertThat(response.status()).isEqualTo(PurchaseOrderStatus.DRAFT);
        assertThat(response.subtotal()).isEqualByComparingTo("59.97");
        assertThat(response.taxAmount()).isEqualByComparingTo("4.55");
        assertThat(response.totalAmount()).isEqualByComparingTo("64.52");
    }

    @Test
    void createPurchaseOrder_rejectsDuplicateProducts() {
        when(supplierRepository.findByIdAndOrganizationId(supplierId, orgId)).thenReturn(Optional.of(supplier));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)).thenReturn(Optional.of(warehouse));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(user);
        when(productRepository.findByIdAndOrganizationId(productId, orgId)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> purchaseOrderService.createPurchaseOrder(
                new CreatePurchaseOrderRequest(
                        null,
                        supplierId,
                        warehouseId,
                        LocalDate.now(),
                        null,
                        BigDecimal.ZERO,
                        null,
                        false,
                        List.of(
                                new PurchaseOrderItemRequest(productId, 2, new BigDecimal("10.00")),
                                new PurchaseOrderItemRequest(productId, 3, new BigDecimal("10.00"))
                        )
                ),
                principal))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Duplicate product");
    }

    @Test
    void receivePurchaseOrder_transitionsPartialToReceivedAndAppliesInventory() {
        UUID poId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();

        PurchaseOrder po = new PurchaseOrder();
        po.setId(poId);
        po.setOrganizationId(orgId);
        po.setPoNumber("PO-100");
        po.setSupplier(supplier);
        po.setWarehouse(warehouse);
        po.setStatus(PurchaseOrderStatus.ORDERED);
        po.setOrderDate(LocalDate.now());
        po.setCreatedBy(user);

        PurchaseOrderItem item = new PurchaseOrderItem();
        item.setId(itemId);
        item.setOrganizationId(orgId);
        item.setPurchaseOrder(po);
        item.setProduct(product);
        item.setQuantityOrdered(10);
        item.setQuantityReceived(0);
        item.setUnitCost(new BigDecimal("5.00"));
        item.setLineTotal(new BigDecimal("50.00"));
        po.getItems().add(item);

        when(purchaseOrderRepository.findWithDetailsByIdAndOrganizationId(poId, orgId)).thenReturn(Optional.of(po));
        when(warehouseRepository.findByIdAndOrganizationId(warehouseId, orgId)).thenReturn(Optional.of(warehouse));
        when(userRepository.getReferenceById(principal.getUserId())).thenReturn(user);
        when(inventoryService.applyStockChange(any(), any(), any(), any(), eq(4), any(), any(), any(), any(), any()))
                .thenReturn(new Inventory());
        when(inventoryService.applyStockChange(any(), any(), any(), any(), eq(6), any(), any(), any(), any(), any()))
                .thenReturn(new Inventory());
        when(purchaseOrderRepository.save(any(PurchaseOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        PurchaseOrderDetailResponse partial = purchaseOrderService.receivePurchaseOrder(
                poId,
                new ReceivePurchaseOrderRequest(List.of(new ReceivePurchaseOrderItemRequest(itemId, 4))),
                principal);
        assertThat(partial.status()).isEqualTo(PurchaseOrderStatus.PARTIALLY_RECEIVED);

        PurchaseOrderDetailResponse full = purchaseOrderService.receivePurchaseOrder(poId, null, principal);
        assertThat(full.status()).isEqualTo(PurchaseOrderStatus.RECEIVED);
        assertThat(full.receivedAt()).isNotNull();

        verify(inventoryService).applyStockChange(
                eq(orgId), eq(warehouse), eq(product), eq(MovementType.PURCHASE_RECEIPT),
                eq(6), eq(ReferenceType.PURCHASE_ORDER), eq(poId), eq(null), any(), eq(user));
    }

    @Test
    void getPurchaseOrder_crossTenant_throwsResourceNotFound() {
        UUID foreignOrderId = UUID.randomUUID();
        when(purchaseOrderRepository.findWithDetailsByIdAndOrganizationId(foreignOrderId, orgId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> purchaseOrderService.getPurchaseOrder(foreignOrderId))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
